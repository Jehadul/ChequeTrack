package com.chequetrack.lifecycle.repository;

import com.chequetrack.lifecycle.domain.ApprovalRequest;
import com.chequetrack.lifecycle.domain.ApprovalStatus;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/** Branch-scoped: JPQL queries are limited by the branch filter automatically. */
public interface ApprovalRequestRepository extends JpaRepository<ApprovalRequest, Long> {

    /** Requests whose waiting step needs this role, not made by this user. */
    @Query("""
            select distinct r from ApprovalRequest r join r.steps s
             where r.status = com.chequetrack.lifecycle.domain.ApprovalStatus.PENDING
               and s.status = com.chequetrack.lifecycle.domain.StepStatus.WAITING
               and s.stepOrder = r.currentStep
               and s.roleId = :roleId
               and r.requestedById <> :userId
             order by r.requestedAt
            """)
    List<ApprovalRequest> findInbox(@Param("roleId") Long roleId, @Param("userId") Long userId);

    @Query("""
            select count(distinct r) from ApprovalRequest r join r.steps s
             where r.status = com.chequetrack.lifecycle.domain.ApprovalStatus.PENDING
               and s.status = com.chequetrack.lifecycle.domain.StepStatus.WAITING
               and s.stepOrder = r.currentStep
               and s.roleId = :roleId
               and r.requestedById <> :userId
            """)
    long countInbox(@Param("roleId") Long roleId, @Param("userId") Long userId);

    List<ApprovalRequest> findByRequestedByIdOrderByRequestedAtDesc(Long userId, Limit limit);

    Optional<ApprovalRequest> findByRecordTypeAndRecordIdAndStatus(String recordType, Long recordId, ApprovalStatus status);

    List<ApprovalRequest> findByRecordTypeAndRecordIdOrderByRequestedAtDesc(String recordType, Long recordId);

    /**
     * Is there someone who could decide a step: an enabled user of the role, other than the requester, whose role may
     * decide approvals and who can see the record's branch (all branches, or the branch among theirs)?
     */
    @Query(value = """
            select exists(select 1 from app_user u
                          where u.company_id = :companyId and u.role_id = :roleId and u.id <> :requesterId
                            and u.enabled = true and u.deleted = false
                            and (u.all_branches = true
                                 or exists(select 1 from user_branch ub where ub.user_id = u.id and ub.branch_id = :branchId))
                            and exists(select 1 from role_permission rp
                                       where rp.role_id = u.role_id and rp.permission_code = 'APPROVAL_DECIDE'))
            """, nativeQuery = true)
    boolean hasApprover(@Param("companyId") Long companyId, @Param("branchId") Long branchId,
                        @Param("roleId") Long roleId, @Param("requesterId") Long requesterId);

    @Query(value = "select code from branch where id = :branchId", nativeQuery = true)
    String branchCode(@Param("branchId") Long branchId);
}
