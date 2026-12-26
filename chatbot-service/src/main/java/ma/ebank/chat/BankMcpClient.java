package ma.ebank.chat;

import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
class BankMcpClient {
    private final Map<BankTool, RemoteTool> tools;

    BankMcpClient(List<McpSyncClient> clients, JsonMapper json) {
        Map<BankTool, RemoteTool> discovered = new EnumMap<>(BankTool.class);
        for (McpSyncClient client : clients) {
            var server = client.getServerInfo().name();
            Map<String, Tool> catalog = new HashMap<>();
            String cursor = null;
            do {
                var page = client.listTools(cursor);
                page.tools().forEach(tool -> catalog.put(tool.name(), tool));
                cursor = page.nextCursor();
            } while (cursor != null && !cursor.isBlank());

            for (BankTool tool : BankTool.values()) {
                if (tool.server.equals(server) && catalog.containsKey(tool.toolName)) {
                    Tool remote = catalog.get(tool.toolName);
                    String description = remote.description();
                    if (tool.mutatesData()) {
                        description += " Prépare seulement une demande de confirmation.";
                    }
                    var definition = ToolDefinition.builder().name(tool.toolName).description(description)
                            .inputSchema(json.writeValueAsString(remote.inputSchema())).build();
                    if (discovered.putIfAbsent(tool, new RemoteTool(client, definition)) != null) {
                        throw new IllegalStateException("Deux serveurs MCP exposent " + tool.toolName);
                    }
                }
            }
        }
        if (discovered.size() != BankTool.values().length) {
            throw new IllegalStateException("Les deux serveurs MCP doivent fournir tous les outils bancaires attendus.");
        }
        tools = Map.copyOf(discovered);
    }

    ToolDefinition definition(BankTool tool) {
        return tools.get(tool).definition();
    }

    ToolResult call(BankTool tool, Map<String, Object> arguments) {
        var result = tools.get(tool).client().callTool(new CallToolRequest(tool.toolName, arguments));
        String text = result.content().stream()
                .filter(TextContent.class::isInstance)
                .map(TextContent.class::cast)
                .map(TextContent::text)
                .collect(Collectors.joining("\n"));
        return new ToolResult(Boolean.TRUE.equals(result.isError()), text);
    }

    record ToolResult(boolean error, String text) {
    }

    private record RemoteTool(McpSyncClient client, ToolDefinition definition) {
    }
}
