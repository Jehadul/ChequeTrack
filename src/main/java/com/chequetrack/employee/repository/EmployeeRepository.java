package com.chequetrack.employee.repository;

import com.chequetrack.employee.domain.Employee;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface EmployeeRepository extends JpaRepository<Employee, Long> {

    /** Branch-filtered for the logged-in user (JPQL). {@code active} null = all. */
    @Query("select e from Employee e where (:active is null or e.active = :active) "
            + "and (:q = '' or lower(e.fullName) like :q or lower(e.code) like :q "
            + "or lower(coalesce(e.designation, '')) like :q or lower(coalesce(e.department, '')) like :q)")
    Page<Employee> search(@Param("active") Boolean active, @Param("q") String likeOrEmpty, Pageable pageable);

    Optional<Employee> findByPartyId(Long partyId);

    /** Native, so codes in every branch are checked. */
    @Query(value = "select exists(select 1 from employee where company_id = :companyId and upper(code) = upper(:code) "
            + "and deleted = false)", nativeQuery = true)
    boolean codeTaken(@Param("companyId") Long companyId, @Param("code") String code);
}
