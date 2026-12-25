package com.urbanflow.roadnetwork.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI roadNetworkOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("UrbanFlow Smart — road-network-service")
                        .version("1.0.0")
                        .description("Gestion des capteurs routiers PeMSD7, des arêtes pondérées par noyau gaussien "
                                + "et de la matrice d'adjacence normalisée symétrique D^(-1/2)(A+I)D^(-1/2)."));
    }
}
