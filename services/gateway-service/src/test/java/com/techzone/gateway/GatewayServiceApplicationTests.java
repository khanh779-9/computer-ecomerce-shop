package com.techzone.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayServiceApplicationTests {

    @Test
    void contextLoadsWithConfiguredRoutes() {
        // Verifies Spring Cloud Gateway 5 route property binding and filters boot.
    }
}
