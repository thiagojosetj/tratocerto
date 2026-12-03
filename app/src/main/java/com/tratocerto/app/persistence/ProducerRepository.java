package com.tratocerto.app.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Repositório JPA de produtores rurais. */
public interface ProducerRepository extends JpaRepository<ProducerEntity, String> {

    /** Carrega o registro do produtor com lock pessimista para serializar escritas concorrentes. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM ProducerEntity p WHERE p.id = :id")
    Optional<ProducerEntity> findByIdForUpdate(@Param("id") String id);
}
