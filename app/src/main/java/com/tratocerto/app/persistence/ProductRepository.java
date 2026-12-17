package com.tratocerto.app.persistence;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Repositório JPA de produtos comerciais. */
public interface ProductRepository extends JpaRepository<ProductEntity, String> {

    /** Lista todos os produtos ordenados deterministicamente por nome e identificador. */
    List<ProductEntity> findAllByOrderByNameAscIdAsc();

    /** Carrega produto com lock pessimista para serializar criação/evolução de métricas de loja. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM ProductEntity p WHERE p.id = :id")
    Optional<ProductEntity> findByIdForUpdate(@Param("id") String id);
}
