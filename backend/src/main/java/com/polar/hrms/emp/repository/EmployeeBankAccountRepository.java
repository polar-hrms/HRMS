package com.polar.hrms.emp.repository;

import com.polar.hrms.emp.entity.EmployeeBankAccount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmployeeBankAccountRepository extends JpaRepository<EmployeeBankAccount, UUID> {

    @Query("""
            select b from EmployeeBankAccount b
            where b.employeeId = :employeeId and b.isDeleted = false
            order by b.primary desc, b.createdAt asc
            """)
    List<EmployeeBankAccount> findActiveByEmployee(@Param("employeeId") UUID employeeId);

    @Query("""
            select b from EmployeeBankAccount b
            where b.bankAccountId = :id and b.employeeId = :employeeId
              and b.isDeleted = false
            """)
    Optional<EmployeeBankAccount> findActiveById(@Param("id") UUID id,
                                                  @Param("employeeId") UUID employeeId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update EmployeeBankAccount b set b.primary = false
            where b.employeeId = :employeeId and b.isDeleted = false
              and b.primary = true and b.bankAccountId <> :excludedId
            """)
    int clearPrimary(@Param("employeeId") UUID employeeId,
                     @Param("excludedId") UUID excludedId);
}
