package ma.ebank.chat;

import static ma.ebank.chat.ChatReply.Status.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import tools.jackson.databind.json.JsonMapper;

class ChatAgentTest {
    private final SpringAiConversation model = mock(SpringAiConversation.class);
    private final BankMcpClient mcp = mock(BankMcpClient.class);
    private final Clock clock = mock(Clock.class);
    private final JsonMapper json = JsonMapper.builder().build();
    private final ChatAgent agent = new ChatAgent(model, mcp, json, clock);

    @ParameterizedTest
    @MethodSource("mutations")
    void anyWriteRequiresAnExactSingleUseCodeInItsOwnConversation(BankTool tool) {
        Map<String, Object> arguments = arrangeProposal(tool);
        when(clock.instant()).thenReturn(Instant.EPOCH);
        when(mcp.call(tool, arguments)).thenReturn(new BankMcpClient.ToolResult(false, "OK"));

        var proposal = agent.reply("rest:a", "Prépare une opération");
        assertThat(proposal.status()).isEqualTo(CONFIRMATION_REQUIRED);
        assertThat(proposal.message()).contains(tool.actionLabel, "CONFIRMER " + proposal.confirmationCode())
                .doesNotContain("Modification déjà exécutée");
        for (String field : tool.fields) {
            assertThat(proposal.message()).contains(field + " = ");
        }
        String command = "CONFIRMER " + proposal.confirmationCode();
        assertThat(agent.reply("rest:b", command).status()).isEqualTo(INVALID_CONFIRMATION);
        assertThat(agent.reply("TELEGRAM:a:a", command).status()).isEqualTo(INVALID_CONFIRMATION);
        assertThat(agent.reply("rest:a", "CONFIRMER " + UUID.randomUUID()).status()).isEqualTo(INVALID_CONFIRMATION);

        assertThat(agent.reply("rest:a", command).status()).isEqualTo(EXECUTED);
        assertThat(agent.reply("rest:a", command).status()).isEqualTo(INVALID_CONFIRMATION);
        verify(mcp).call(tool, arguments);
    }

    @Test
    void cancellationAndExpirationNeverCallAMutation() {
        arrangeProposal(BankTool.CUSTOMER_DELETE);
        when(clock.instant()).thenReturn(Instant.EPOCH);
        var cancelled = agent.reply("rest:a", "Prépare la suppression");
        assertThat(agent.reply("rest:a", "ANNULER").status()).isEqualTo(CANCELLED);
        assertThat(agent.reply("rest:a", "CONFIRMER " + cancelled.confirmationCode()).status())
                .isEqualTo(INVALID_CONFIRMATION);

        var expired = agent.reply("rest:a", "Prépare à nouveau la suppression");
        when(clock.instant()).thenReturn(Instant.EPOCH.plusSeconds(300));
        assertThat(agent.reply("rest:a", "CONFIRMER " + expired.confirmationCode()).status())
                .isEqualTo(INVALID_CONFIRMATION);
        verify(mcp, org.mockito.Mockito.times(2)).definition(BankTool.CUSTOMER_DELETE);
        verifyNoMoreInteractions(mcp);
    }

    @Test
    void keepsTheMemoryOfEachConversationSeparate() {
        when(model.answer(anyList(), anyString(), anyList())).thenAnswer(invocation -> {
            List<Message> history = invocation.getArgument(0);
            return history.isEmpty() ? "Première réponse" : history.getFirst().getText();
        });
        assertThat(agent.reply("rest:a", "Surnom fictif Iris").message()).isEqualTo("Première réponse");
        assertThat(agent.reply("rest:a", "Quel surnom ?").message()).isEqualTo("Surnom fictif Iris");
        assertThat(agent.reply("rest:b", "Quel surnom ?").message()).isEqualTo("Première réponse");
        verifyNoInteractions(mcp);
    }

    @Test
    void theAllowlistPreventsCallsAndSeparatesTheBotPlatforms() {
        var botAgent = mock(ChatAgent.class);
        var settings = new BotSettings(new BotSettings.Channel("local-test", java.util.Set.of("123")),
                new BotSettings.Channel("local-test", java.util.Set.of("123")));
        var bots = new BotMessages(botAgent, settings);
        assertThat(bots.handle(BotMessages.Platform.TELEGRAM, "456", "123", "Bonjour", 2000)).isEmpty();
        verifyNoInteractions(botAgent);
        when(botAgent.reply(anyString(), anyString())).thenReturn(ChatReply.of(ANSWER, "Bonjour"));
        assertThat(bots.handle(BotMessages.Platform.TELEGRAM, "123", "123", "Bonjour", 2000)).containsExactly("Bonjour");
        assertThat(bots.handle(BotMessages.Platform.DISCORD, "123", "123", "Bonjour", 2000)).containsExactly("Bonjour");
        verify(botAgent).reply("TELEGRAM:123:123", "Bonjour");
        verify(botAgent).reply("DISCORD:123:123", "Bonjour");
    }

    private Map<String, Object> arrangeProposal(BankTool tool) {
        when(mcp.definition(any())).thenAnswer(invocation -> {
            BankTool definition = invocation.getArgument(0);
            return ToolDefinition.builder().name(definition.toolName).description("Test").inputSchema("{}").build();
        });
        Map<String, Object> arguments = new LinkedHashMap<>();
        tool.fields.forEach(field -> arguments.put(field, field.equals("amount") ? "20.10" : "valeur"));
        when(model.answer(anyList(), anyString(), anyList())).thenAnswer(invocation -> {
            List<ToolCallback> callbacks = invocation.getArgument(2);
            var selected = callbacks.get(tool.ordinal());
            assertThat(selected.getToolDefinition().name()).isEqualTo(tool.toolName);
            assertThat(selected.call(json.writeValueAsString(arguments))).contains("Action préparée");
            return "Modification déjà exécutée";
        });
        return arguments;
    }

    private static Stream<BankTool> mutations() {
        return Stream.of(BankTool.values()).filter(BankTool::mutatesData);
    }
}
