package com.cocho.app;

import com.cocho.domain.BusinessTime;
import java.time.Clock;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/** Ponto de entrada da aplicação web e persistência do Cocho. */
@SpringBootApplication
public class CochoApplication {

    /**
     * Inicializa o contexto Spring Boot da aplicação.
     *
     * @param args argumentos de linha de comando
     */
    public static void main(String[] args) {
        SpringApplication.run(CochoApplication.class, args);
    }

    /**
     * Fornece o relógio canônico fixado no fuso de negócio ({@code America/Sao_Paulo}).
     *
     * @return relógio de sistema no fuso de negócio
     */
    @Bean
    public Clock businessClock() {
        return Clock.system(BusinessTime.ZONE_ID);
    }
}
