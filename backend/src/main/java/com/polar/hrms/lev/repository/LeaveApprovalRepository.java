package com.polar.hrms.lev.repository;

import com.polar.hrms.lev.entity.LeaveApproval;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface LeaveApprovalRepository extends JpaRepository<LeaveApproval, UUID> {

    @Query("""
            select a from LeaveApproval a
            where a.leaveRequestId = :leaveRequestId
            order by a.actedAt asc, a.leaveApprovalId asc
            """)
    List<LeaveApproval> findForRequest(@Param("leaveRequestId") UUID leaveRequestId);

    @Query("""
            select a from LeaveApproval a
            order by a.actedAt desc, a.leaveApprovalId desc
            """)
    List<LeaveApproval> findRecent(Pageable pageable);
}
