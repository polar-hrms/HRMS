package com.polar.hrms.org.repository;

import com.polar.hrms.org.entity.EstablishmentType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EstablishmentTypeRepository extends JpaRepository<EstablishmentType, UUID> {

    @Query("""
            select e from EstablishmentType e
            where e.isDeleted = false
            order by e.typeName asc
            """)
    List<EstablishmentType> findActive();

    @Query("""
            select e from EstablishmentType e
            where e.establishmentTypeId = :id and e.isDeleted = false
            """)
    Optional<EstablishmentType> findActiveById(@Param("id") UUID id);

    @Query("""
            select count(e) > 0 from EstablishmentType e
            where e.isDeleted = false and e.typeCode = :code
            """)
    boolean existsActiveCode(@Param("code") String code);

    @Query("""
            select count(e) > 0 from EstablishmentType e
            where e.isDeleted = false and e.typeCode = :code
              and e.establishmentTypeId <> :excludedId
            """)
    boolean existsActiveCodeExcluding(@Param("code") String code,
            @Param("excludedId") UUID excludedId);
}
