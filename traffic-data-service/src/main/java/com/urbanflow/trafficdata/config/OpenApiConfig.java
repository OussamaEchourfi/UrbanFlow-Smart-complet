package com.urbanflow.trafficdata.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI trafficDataOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("UrbanFlow Smart — traffic-data-service")
                        .version("1.0.0")
                        .description("Import en streaming des séries de vitesses PeMSD7, consultation de l'historique "
                                + "par capteur et exposition de la fenêtre glissante (48 x 50) pour la prévision."));
    }
}
