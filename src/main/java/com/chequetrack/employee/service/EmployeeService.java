package com.chequetrack.employee.service;

import com.chequetrack.common.event.AuditEvent;
import com.chequetrack.common.event.Changes;
import com.chequetrack.common.exception.BusinessException;
import com.chequetrack.employee.EmployeePermissions;
import com.chequetrack.employee.domain.Employee;
import com.chequetrack.employee.dto.EmployeeForm;
import com.chequetrack.employee.repository.EmployeeRepository;
import com.chequetrack.organization.scope.BranchScope;
import com.chequetrack.security.service.CurrentUser;
import com.chequetrack.setup.domain.BankBranch;
import com.chequetrack.setup.domain.Party;
import com.chequetrack.setup.domain.PartyType;
import com.chequetrack.setup.repository.PartyRepository;
import com.chequetrack.setup.service.BankService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EmployeeService {

    public static final int PAGE_SIZE = 25;
    /** Prefix of the party code made for each employee, so it never clashes with a customer or supplier code. */
    static final String PARTY_PREFIX = "EMP-";

    private static final String VIEW = "hasAuthority('" + EmployeePermissions.EMPLOYEE_VIEW + "')";
    private static final String MANAGE = "hasAuthority('" + EmployeePermissions.EMPLOYEE_MANAGE + "')";

    private final EmployeeRepository employeeRepository;
    private final PartyRepository partyRepository;
    private final BankService bankService;
    private final BranchScope branchScope;
    private final ApplicationEventPublisher events;

    public EmployeeService(EmployeeRepository employeeRepository, PartyRepository partyRepository,
                           BankService bankService, BranchScope branchScope, ApplicationEventPublisher events) {
        this.employeeRepository = employeeRepository;
        this.partyRepository = partyRepository;
        this.bankService = bankService;
        this.branchScope = branchScope;
        this.events = events;
    }

    /** Employees of the user's branches; {@code active} null lists everyone. */
    @Transactional(readOnly = true)
    @PreAuthorize(VIEW)
    public Page<Employee> search(Boolean active, String query, int page) {
        String q = query == null || query.isBlank() ? ""
                : "%" + query.trim().toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        return employeeRepository.search(active, q, PageRequest.of(Math.max(page, 0), PAGE_SIZE, Sort.by("fullName")));
    }

    @Transactional(readOnly = true)
    @PreAuthorize(VIEW)
    public Employee get(Long id) {
        Employee e = branchScope.require(employeeRepository.findById(id), "Employee", id);
        // load what the pages show (open-in-view is off)
        e.getParty().getName();
        if (e.getBankBranch() != null) {
            e.getBankBranch().getBank().getName();
        }
        return e;
    }

    @Transactional(readOnly = true)
    @PreAuthorize(MANAGE)
    public EmployeeForm editForm(Long id) {
        Employee e = get(id);
        EmployeeForm form = new EmployeeForm();
        form.setId(e.getId());
        form.setVersion(e.getVersion());
        form.setBranchId(e.getBranchId());
        form.setCode(e.getCode());
        form.setFullName(e.getFullName());
        form.setDesignation(e.getDesignation());
        form.setDepartment(e.getDepartment());
        form.setPhone(e.getPhone());
        form.setEmail(e.getEmail());
        form.setJoinDate(e.getJoinDate());
        form.setBankBranchId(e.getBankBranch() == null ? null : e.getBankBranch().getId());
        form.setBankAccountNumber(e.getBankAccountNumber());
        form.setMonthlySalary(e.getMonthlySalary());
        return form;
    }

    /** Adds the employee and the party their cheques are written to. */
    @Transactional
    @PreAuthorize(MANAGE)
    public Employee create(EmployeeForm form) {
        Long companyId = CurrentUser.get().getCompanyId();
        Long branchId = branchScope.branchForNewRecord(form.getBranchId());
        String code = form.getCode().trim().toUpperCase();
        String partyCode = PARTY_PREFIX + code;
        if (employeeRepository.codeTaken(companyId, code) || partyRepository.existsByCompanyIdAndCodeIgnoreCase(companyId, partyCode)) {
            throw new BusinessException("Employee code '" + code + "' is already used.");
        }
        BankBranch bankBranch = bankBranch(form.getBankBranchId());

        Party party = Party.create(companyId, partyCode);
        party.update(PartyType.EMPLOYEE, form.getFullName(), null, form.getPhone(), form.getEmail(), null, null);
        Employee e = Employee.create(companyId, branchId, party, code);
        apply(e, form, bankBranch);
        try {
            partyRepository.save(party);
            employeeRepository.saveAndFlush(e);
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException("Employee code '" + code + "' was taken at the same moment. Choose another.");
        }
        events.publishEvent(AuditEvent.of("EMPLOYEE_CREATED", Employee.RECORD_TYPE, e.getId(),
                "Added employee " + e.getLabel() + ", monthly salary Tk " + e.getMonthlySalary().toPlainString()));
        return e;
    }

    @Transactional
    @PreAuthorize(MANAGE)
    public void update(Long id, EmployeeForm form) {
        Employee e = get(id);
        e.checkVersion(form.getVersion());
        form.setMonthlySalary(form.getMonthlySalary().setScale(2, java.math.RoundingMode.HALF_UP));
        BankBranch bankBranch = bankBranch(form.getBankBranchId());
        Long branchId = form.getBranchId() == null || form.getBranchId().equals(e.getBranchId())
                ? e.getBranchId() : branchScope.branchForNewRecord(form.getBranchId());
        Changes changes = new Changes()
                .add("fullName", e.getFullName(), form.getFullName())
                .add("designation", e.getDesignation(), form.getDesignation())
                .add("department", e.getDepartment(), form.getDepartment())
                .add("phone", e.getPhone(), form.getPhone())
                .add("email", e.getEmail(), form.getEmail() == null ? null : form.getEmail().toLowerCase())
                .add("joinDate", e.getJoinDate(), form.getJoinDate())
                .add("bankBranch", e.getBankBranch() == null ? null : e.getBankBranch().getLabel(),
                        bankBranch == null ? null : bankBranch.getLabel())
                .add("bankAccountNumber", e.getBankAccountNumber(), form.getBankAccountNumber())
                .add("monthlySalary", e.getMonthlySalary(), form.getMonthlySalary())
                .add("branchId", e.getBranchId(), branchId);
        apply(e, form, bankBranch);
        if (!branchId.equals(e.getBranchId())) {
            e.changeBranch(branchId);
        }
        Party party = e.getParty();
        party.update(PartyType.EMPLOYEE, e.getFullName(), null, e.getPhone(), e.getEmail(), null, null);
        if (!changes.isEmpty()) {
            events.publishEvent(AuditEvent.of("EMPLOYEE_UPDATED", Employee.RECORD_TYPE, e.getId(),
                    "Updated employee " + e.getLabel(), changes));
        }
    }

    /** An inactive employee no longer appears in the cheque form; their cheques stay. */
    @Transactional
    @PreAuthorize(MANAGE)
    public void setActive(Long id, boolean active) {
        Employee e = get(id);
        if (e.isActive() != active) {
            e.setActive(active);
            e.getParty().setActive(active);
            events.publishEvent(AuditEvent.of(active ? "EMPLOYEE_ACTIVATED" : "EMPLOYEE_DEACTIVATED", Employee.RECORD_TYPE,
                    e.getId(), (active ? "Activated employee " : "Deactivated employee ") + e.getLabel()));
        }
    }

    private BankBranch bankBranch(Long id) {
        if (id == null) {
            return null;
        }
        BankBranch b = bankService.getBranch(id);
        if (!b.isActive()) {
            throw new BusinessException("The bank branch " + b.getLabel() + " is inactive.");
        }
        return b;
    }

    private static void apply(Employee e, EmployeeForm form, BankBranch bankBranch) {
        e.update(form.getFullName(), form.getDesignation(), form.getDepartment(), form.getPhone(), form.getEmail(),
                form.getJoinDate(), bankBranch, form.getBankAccountNumber(), form.getMonthlySalary());
    }
}
