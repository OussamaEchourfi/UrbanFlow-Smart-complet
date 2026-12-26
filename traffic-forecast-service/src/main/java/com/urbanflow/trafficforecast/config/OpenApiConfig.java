package com.urbanflow.trafficforecast.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI trafficForecastOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("UrbanFlow Smart — traffic-forecast-service")
                        .version("1.0.0")
                        .description("Orchestration des prévisions de vitesse (+5, +10, +15 min) avec LSTM et GCN_LSTM, "
                                + "archivage en base et calcul de comparaison observé/prédit (MAE, RMSE)."));
    }
}
