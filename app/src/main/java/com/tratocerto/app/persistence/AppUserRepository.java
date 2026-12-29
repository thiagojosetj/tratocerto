package com.tratocerto.app.persistence;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Repositório JPA de contas de acesso. */
public interface AppUserRepository extends JpaRepository<AppUserEntity, String> {

    /** Busca usuário pelo identificador de login. */
    Optional<AppUserEntity> findByUsername(String username);

    /** Verifica em tempo real se a conta permanece habilitada para manter sessões HTTP ativas (F2-18). */
    boolean existsByIdAndEnabledTrue(String id);
}
