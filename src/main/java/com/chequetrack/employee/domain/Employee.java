package com.chequetrack.employee.domain;

import com.chequetrack.common.domain.Text;
import com.chequetrack.organization.scope.BranchScopedEntity;
import com.chequetrack.setup.domain.BankBranch;
import com.chequetrack.setup.domain.Party;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.SQLRestriction;

import java.math.BigDecimal;
import java.time.LocalDate;

@Getter
@Entity
@Table(name = "employee")
@SQLRestriction("deleted = false")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Employee extends BranchScopedEntity {

    public static final String RECORD_TYPE = "Employee";

    /** The party cheques are written to; same name, phone and email as the employee. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "party_id", nullable = false, updatable = false)
    private Party party;

    @Column(nullable = false, length = 16, updatable = false)
    private String code;

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    @Column(length = 100)
    private String designation;

    @Column(length = 100)
    private String department;

    @Column(length = 50)
    private String phone;

    @Column(length = 150)
    private String email;

    @Column(name = "join_date")
    private LocalDate joinDate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "bank_branch_id")
    private BankBranch bankBranch;

    @Column(name = "bank_account_number", length = 30)
    private String bankAccountNumber;

    @Column(name = "monthly_salary", nullable = false, precision = 18, scale = 2)
    private BigDecimal monthlySalary = BigDecimal.ZERO;

    @Column(nullable = false)
    private boolean active = true;

    public static Employee create(Long companyId, Long branchId, Party party, String code) {
        Employee e = new Employee();
        e.assignScope(companyId, branchId);
        e.party = party;
        e.code = Text.code(code);
        return e;
    }

    public void update(String fullName, String designation, String department, String phone, String email,
                       LocalDate joinDate, BankBranch bankBranch, String bankAccountNumber, BigDecimal monthlySalary) {
        this.fullName = fullName.trim();
        this.designation = Text.clean(designation);
        this.department = Text.clean(department);
        this.phone = Text.clean(phone);
        this.email = email == null || email.isBlank() ? null : email.trim().toLowerCase();
        this.joinDate = joinDate;
        this.bankBranch = bankBranch;
        this.bankAccountNumber = Text.clean(bankAccountNumber);
        this.monthlySalary = monthlySalary;
    }

    public void changeBranch(Long branchId) {
        moveToBranch(branchId);
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    /** "E001 - Rahim Uddin" */
    public String getLabel() {
        return code + " - " + fullName;
    }
}
