package ma.ebank.customer;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"eureka.client.enabled=false", "spring.profiles.active=demo"})
class CustomerApiTest {
    @LocalServerPort
    int port;

    @Test
    void servesDemoDataAndValidatesTheCrud() {
        RestClient api = RestClient.create("http://127.0.0.1:" + port + "/api/customers");
        assertThat(api.get().retrieve().body(CustomerView[].class))
                .extracting(CustomerView::email).contains("lina@example.test", "yassine@example.test");

        var input = new CustomerInput("Nora", "Alaoui", "Nora@example.test");
        var created = api.post().body(input).retrieve().toEntity(CustomerView.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        var customer = created.getBody();
        assertThat(customer.email()).isEqualTo("nora@example.test");
        String path = "/" + customer.id();
        assertThat(api.get().uri(path).retrieve().body(CustomerView.class)).isEqualTo(customer);

        assertThat(api.post().body(new CustomerInput("", "Alaoui", "incorrect"))
                .<org.springframework.http.HttpStatusCode>exchange((request, response) -> response.getStatusCode())).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(api.post().body(input).<org.springframework.http.HttpStatusCode>exchange((request, response) -> response.getStatusCode()))
                .isEqualTo(HttpStatus.CONFLICT);

        var updated = api.put().uri(path).body(new CustomerInput("Nora", "Amrani", input.email()))
                .retrieve().body(CustomerView.class);
        assertThat(updated.lastName()).isEqualTo("Amrani");
        assertThat(api.delete().uri(path).retrieve().toBodilessEntity().getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(api.get().uri(path).<org.springframework.http.HttpStatusCode>exchange((request, response) -> response.getStatusCode()))
                .isEqualTo(HttpStatus.NOT_FOUND);
    }
}
