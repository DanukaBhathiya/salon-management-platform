package io.github.danukabhathiya.salon;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class SalonApplicationTests extends ApiTest {

    @Test
    void healthIsUpWithRealDatabase() {
        var response = get("/actuator/health");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).contains("\"status\":\"UP\"");
    }

    @Test
    void otherActuatorEndpointsAreNotPublic() {
        assertThat(get("/actuator/env").getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void apiDocsAreOffByDefault() {
        assertThat(get("/v3/api-docs").getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
