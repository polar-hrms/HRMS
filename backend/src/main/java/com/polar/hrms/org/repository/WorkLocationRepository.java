package com.polar.hrms.org.repository;

import com.polar.hrms.org.entity.WorkLocation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkLocationRepository extends JpaRepository<WorkLocation, UUID> {

    long countByIsDeletedFalse();

    @Query("select w from WorkLocation w where w.workLocationId = :id and w.isDeleted = false")
    Optional<WorkLocation> findActiveById(@Param("id") UUID id);

    @Query("""
            select w from WorkLocation w
            where w.isDeleted = false
              and (coalesce(:q, '') = ''
                   or lower(w.workLocationName) like :q
                   or lower(w.workLocationCode) like :q)
              and (:branchId is null or w.branchId = :branchId)
            """)
    Page<WorkLocation> search(
            @Param("q") String q,
            @Param("branchId") UUID branchId,
            Pageable pageable);

    @Query("""
            select w from WorkLocation w
            where w.isDeleted = false and w.branchId = :branchId
            order by w.workLocationName asc
            """)
    List<WorkLocation> findAllActiveByBranch(@Param("branchId") UUID branchId);

    @Query("""
            select count(w) > 0 from WorkLocation w
            where w.isDeleted = false and lower(w.workLocationCode) = lower(:code)
            """)
    boolean existsActiveCode(@Param("code") String code);

    @Query("""
            select count(w) > 0 from WorkLocation w
            where w.isDeleted = false
              and lower(w.workLocationCode) = lower(:code)
              and w.workLocationId <> :excludedId
            """)
    boolean existsActiveCodeExcluding(
            @Param("code") String code,
            @Param("excludedId") UUID excludedId);
}
