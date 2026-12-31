package com.polar.hrms.org.repository;

import com.polar.hrms.org.entity.Division;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DivisionRepository extends JpaRepository<Division, UUID> {

    @Query("select d from Division d where d.divisionId = :id and d.isDeleted = false")
    Optional<Division> findActiveById(@Param("id") UUID id);

    @Query("""
            select d from Division d
            where d.isDeleted = false
              and (coalesce(:q, '') = ''
                   or lower(d.divisionName) like :q
                   or lower(d.divisionCode) like :q)
            """)
    Page<Division> search(@Param("q") String q, Pageable pageable);

    @Query("select d from Division d where d.isDeleted = false order by d.divisionName asc")
    List<Division> findAllActive();

    @Query("""
            select count(d) > 0 from Division d
            where d.isDeleted = false and lower(d.divisionCode) = lower(:code)
            """)
    boolean existsActiveCode(@Param("code") String code);

    @Query("""
            select count(d) > 0 from Division d
            where d.isDeleted = false
              and lower(d.divisionCode) = lower(:code)
              and d.divisionId <> :excludedId
            """)
    boolean existsActiveCodeExcluding(@Param("code") String code,
                                      @Param("excludedId") UUID excludedId);

    long countByIsDeletedFalse();
}
