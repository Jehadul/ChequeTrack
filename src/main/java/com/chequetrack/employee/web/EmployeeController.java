package com.chequetrack.employee.web;

import com.chequetrack.common.exception.BusinessException;
import com.chequetrack.employee.EmployeePermissions;
import com.chequetrack.employee.domain.Employee;
import com.chequetrack.employee.dto.EmployeeForm;
import com.chequetrack.employee.service.EmployeeService;
import com.chequetrack.issued.IssuedPermissions;
import com.chequetrack.issued.service.IssuedChequeService;
import com.chequetrack.organization.scope.BranchScope;
import com.chequetrack.security.service.CurrentUser;
import com.chequetrack.setup.service.BankService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

@Controller
@RequestMapping("/employees")
@PreAuthorize("hasAuthority('" + EmployeePermissions.EMPLOYEE_VIEW + "')")
public class EmployeeController {

    private static final String MANAGE = "hasAuthority('" + EmployeePermissions.EMPLOYEE_MANAGE + "')";
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);

    private final EmployeeService employeeService;
    private final IssuedChequeService chequeService;
    private final BankService bankService;
    private final BranchScope branchScope;
    private final Clock clock;

    public EmployeeController(EmployeeService employeeService, IssuedChequeService chequeService, BankService bankService,
                              BranchScope branchScope, Clock clock) {
        this.employeeService = employeeService;
        this.chequeService = chequeService;
        this.bankService = bankService;
        this.branchScope = branchScope;
        this.clock = clock;
    }

    @GetMapping
    public String list(@RequestParam(defaultValue = "active") String status, @RequestParam(required = false) String q,
                       @RequestParam(defaultValue = "0") int page, Model model) {
        Boolean active = switch (status) {
            case "inactive" -> false;
            case "all" -> null;
            default -> true;
        };
        model.addAttribute("employees", employeeService.search(active, q, page));
        model.addAttribute("status", status);
        model.addAttribute("q", q);
        return "employee/list";
    }

    @GetMapping("/new")
    @PreAuthorize(MANAGE)
    public String newForm(Model model) {
        EmployeeForm form = new EmployeeForm();
        form.setBranchId(CurrentUser.get().getHomeBranchId());
        model.addAttribute("form", form);
        return showForm(model);
    }

    @PostMapping
    @PreAuthorize(MANAGE)
    public String create(@Valid @ModelAttribute("form") EmployeeForm form, BindingResult binding, Model model,
                         RedirectAttributes redirect) {
        if (!binding.hasErrors()) {
            try {
                Employee e = employeeService.create(form);
                redirect.addFlashAttribute("successMessage", "Employee " + e.getLabel() + " added.");
                return "redirect:/employees/" + e.getId();
            } catch (BusinessException ex) {
                binding.reject("employee", ex.getMessage());
            }
        }
        return showForm(model);
    }

    /** The employee, the cheques written to them, and Write cheque with their salary filled in. */
    @GetMapping("/{id}")
    public String view(@PathVariable Long id, Model model) {
        Employee e = employeeService.get(id);
        model.addAttribute("e", e);
        boolean canSeeCheques = CurrentUser.get().hasPermission(IssuedPermissions.ISSUED_VIEW);
        if (canSeeCheques) {
            model.addAttribute("cheques", chequeService.search(null, e.getParty().getId(), null, null, null, null, 0));
        }
        model.addAttribute("canSeeCheques", canSeeCheques);
        model.addAttribute("canWrite", e.isActive() && CurrentUser.get().hasPermission(IssuedPermissions.ISSUED_MANAGE));
        model.addAttribute("canManage", CurrentUser.get().hasPermission(EmployeePermissions.EMPLOYEE_MANAGE));
        String month = LocalDate.now(clock).format(MONTH);
        model.addAttribute("salaryChequeUrl", chequeUrl(e, e.getMonthlySalary().signum() > 0 ? e.getMonthlySalary().toPlainString() : null,
                "Salary for " + month));
        model.addAttribute("otherChequeUrl", chequeUrl(e, null, null));
        model.addAttribute("month", month);
        return "employee/view";
    }

    @GetMapping("/{id}/edit")
    @PreAuthorize(MANAGE)
    public String editForm(@PathVariable Long id, Model model) {
        model.addAttribute("form", employeeService.editForm(id));
        model.addAttribute("employee", employeeService.get(id));
        return showForm(model);
    }

    @PostMapping("/{id}")
    @PreAuthorize(MANAGE)
    public String update(@PathVariable Long id, @Valid @ModelAttribute("form") EmployeeForm form, BindingResult binding,
                         Model model, RedirectAttributes redirect) {
        form.setId(id);
        if (!binding.hasErrors()) {
            try {
                employeeService.update(id, form);
                redirect.addFlashAttribute("successMessage", form.getFullName() + " saved.");
                return "redirect:/employees/" + id;
            } catch (BusinessException ex) {
                binding.reject("employee", ex.getMessage());
            }
        }
        model.addAttribute("employee", employeeService.get(id));
        return showForm(model);
    }

    @PostMapping("/{id}/activate")
    @PreAuthorize(MANAGE)
    public String activate(@PathVariable Long id, RedirectAttributes redirect) {
        employeeService.setActive(id, true);
        redirect.addFlashAttribute("successMessage", "Employee activated.");
        return "redirect:/employees/" + id;
    }

    @PostMapping("/{id}/deactivate")
    @PreAuthorize(MANAGE)
    public String deactivate(@PathVariable Long id, RedirectAttributes redirect) {
        employeeService.setActive(id, false);
        redirect.addFlashAttribute("successMessage", "Employee deactivated. Their cheques stay; no new cheques can be written to them.");
        return "redirect:/employees/" + id;
    }

    private static String chequeUrl(Employee e, String amount, String narration) {
        return UriComponentsBuilder.fromPath("/issued/new")
                .queryParam("partyId", e.getParty().getId())
                .queryParamIfPresent("amount", java.util.Optional.ofNullable(amount))
                .queryParamIfPresent("narration", java.util.Optional.ofNullable(narration))
                .encode().build().toUriString();
    }

    private String showForm(Model model) {
        model.addAttribute("branches", branchScope.selectableBranches());
        model.addAttribute("bankBranches", bankService.selectableBranches());
        return "employee/form";
    }
}
