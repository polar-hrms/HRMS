package com.polar.hrms.org.repository;

import com.polar.hrms.org.entity.CustomFieldDefinition;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CustomFieldDefinitionRepository extends JpaRepository<CustomFieldDefinition, UUID> {

    @Query("""
            select d from CustomFieldDefinition d
            where d.isDeleted = false
            order by d.sortOrder asc, d.label asc
            """)
    List<CustomFieldDefinition> findAllVisible();

    @Query("""
            select d from CustomFieldDefinition d
            where d.customFieldId = :id and d.isDeleted = false
            """)
    Optional<CustomFieldDefinition> findActiveById(@Param("id") UUID id);

    @Query("""
            select count(d) > 0 from CustomFieldDefinition d
            where d.isDeleted = false and d.fieldKey = :fieldKey
            """)
    boolean existsFieldKey(@Param("fieldKey") String fieldKey);

    @Query("""
            select count(d) > 0 from CustomFieldDefinition d
            where d.isDeleted = false and d.fieldKey = :fieldKey
              and d.customFieldId <> :excludedId
            """)
    boolean existsFieldKeyExcluding(
            @Param("fieldKey") String fieldKey,
            @Param("excludedId") UUID excludedId);
}
