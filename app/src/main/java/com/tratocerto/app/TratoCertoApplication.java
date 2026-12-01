package com.tratocerto.app;

import com.tratocerto.domain.BusinessTime;
import java.time.Clock;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/** Ponto de entrada da aplicação web e persistência do TratoCerto. */
@SpringBootApplication
public class TratoCertoApplication {

    /**
     * Inicializa o contexto Spring Boot da aplicação.
     *
     * @param args argumentos de linha de comando
     */
    public static void main(String[] args) {
        SpringApplication.run(TratoCertoApplication.class, args);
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
