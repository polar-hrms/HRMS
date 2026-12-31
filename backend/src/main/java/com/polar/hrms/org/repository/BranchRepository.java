package com.polar.hrms.org.repository;

import com.polar.hrms.org.entity.Branch;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BranchRepository extends JpaRepository<Branch, UUID> {

    @Query("select b from Branch b where b.branchId = :id and b.isDeleted = false")
    Optional<Branch> findActiveById(@Param("id") UUID id);

    @Query("""
            select b from Branch b
            where b.isDeleted = false
              and (coalesce(:q, '') = ''
                   or lower(b.branchName) like :q
                   or lower(b.branchCode) like :q)
            """)
    Page<Branch> search(@Param("q") String q, Pageable pageable);

    @Query("""
            select b from Branch b
            where b.isDeleted = false
            order by b.branchName asc
            """)
    List<Branch> findAllActive();

    @Query("""
            select count(b) > 0 from Branch b
            where b.isDeleted = false and lower(b.branchCode) = lower(:code)
            """)
    boolean existsActiveCode(@Param("code") String code);

    @Query("""
            select count(b) > 0 from Branch b
            where b.isDeleted = false
              and lower(b.branchCode) = lower(:code)
              and b.branchId <> :excludedId
            """)
    boolean existsActiveCodeExcluding(
            @Param("code") String code,
            @Param("excludedId") UUID excludedId);
}
