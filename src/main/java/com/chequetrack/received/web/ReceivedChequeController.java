package com.chequetrack.received.web;

import com.chequetrack.attachment.domain.AttachmentCategory;
import com.chequetrack.attachment.service.AttachmentService;
import com.chequetrack.audit.service.AuditQueryService;
import com.chequetrack.common.exception.BusinessException;
import com.chequetrack.lifecycle.domain.ChequeLifecycles;
import com.chequetrack.lifecycle.domain.ReceivedStatus;
import com.chequetrack.lifecycle.service.ApprovalService;
import com.chequetrack.lifecycle.service.TransitionInput;
import com.chequetrack.lifecycle.service.TransitionOutcome;
import com.chequetrack.lifecycle.service.TransitionService;
import com.chequetrack.organization.scope.BranchScope;
import com.chequetrack.received.ReceivedPermissions;
import com.chequetrack.received.domain.ChequeType;
import com.chequetrack.received.domain.ReceivedCheque;
import com.chequetrack.received.dto.BulkChequeForm;
import com.chequetrack.received.dto.ChequeForm;
import com.chequetrack.received.service.ChequeScanService;
import com.chequetrack.received.service.ReceivedChequeLifecycle;
import com.chequetrack.received.service.ReceivedChequeService;
import com.chequetrack.security.service.CurrentUser;
import com.chequetrack.common.domain.AmountInWords;
import com.chequetrack.organization.service.CompanyService;
import com.chequetrack.setup.domain.CompanySettings;
import com.chequetrack.setup.domain.OpenItem;
import com.chequetrack.setup.domain.OpenItemStatus;
import com.chequetrack.setup.domain.OpenItemType;
import com.chequetrack.setup.service.OpenItemService;
import com.chequetrack.setup.domain.PartyType;
import com.chequetrack.setup.domain.Reason;
import com.chequetrack.setup.domain.ReasonType;
import com.chequetrack.setup.service.BankService;
import com.chequetrack.setup.service.PartyService;
import com.chequetrack.setup.service.ReasonService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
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
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Controller
@RequestMapping("/received")
public class ReceivedChequeController {

    private static final String MANAGE = "hasAuthority('" + ReceivedPermissions.RECEIVED_MANAGE + "')";

    /** Reason list offered for each action (others take a free-text reason). */
    private static final Map<String, ReasonType> REASON_LISTS = Map.of(
            "BOUNCE", ReasonType.BOUNCE, "DEFER", ReasonType.DEFER, "RETURN", ReasonType.RETURN,
            "REPLACE", ReasonType.REPLACE, "CANCEL", ReasonType.CANCEL);

    /** Status tabs of the register. */
    private static final Map<String, Set<ReceivedStatus>> TABS = Map.of(
            "in-hand", EnumSet.of(ReceivedStatus.IN_HAND),
            "deposited", EnumSet.of(ReceivedStatus.DEPOSITED),
            "bounced", EnumSet.of(ReceivedStatus.BOUNCED),
            "cleared", EnumSet.of(ReceivedStatus.CLEARED),
            "closed", EnumSet.of(ReceivedStatus.RETURNED, ReceivedStatus.REPLACED, ReceivedStatus.WRITTEN_OFF, ReceivedStatus.CANCELLED),
            "all", EnumSet.allOf(ReceivedStatus.class));

    private final ReceivedChequeService chequeService;
    private final TransitionService transitionService;
    private final ApprovalService approvalService;
    private final PartyService partyService;
    private final BankService bankService;
    private final ReasonService reasonService;
    private final AuditQueryService auditQueryService;
    private final AttachmentService attachmentService;
    private final BranchScope branchScope;
    private final ChequeScanService scanService;
    private final OpenItemService openItemService;
    private final CompanyService companyService;
    private final Clock clock;

    public ReceivedChequeController(ReceivedChequeService chequeService,
                                    TransitionService transitionService,
                                    ApprovalService approvalService,
                                    PartyService partyService,
                                    BankService bankService,
                                    ReasonService reasonService,
                                    AuditQueryService auditQueryService,
                                    AttachmentService attachmentService,
                                    BranchScope branchScope,
                                    ChequeScanService scanService,
                                    OpenItemService openItemService,
                                    CompanyService companyService,
                                    Clock clock) {
        this.chequeService = chequeService;
        this.transitionService = transitionService;
        this.approvalService = approvalService;
        this.partyService = partyService;
        this.bankService = bankService;
        this.reasonService = reasonService;
        this.auditQueryService = auditQueryService;
        this.attachmentService = attachmentService;
        this.branchScope = branchScope;
        this.scanService = scanService;
        this.openItemService = openItemService;
        this.companyService = companyService;
        this.clock = clock;
    }

    // ---- register ------------------------------------------------------------------------------

    @GetMapping
    public String list(@RequestParam(defaultValue = "in-hand") String tab,
                       @RequestParam(required = false) Long partyId,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @RequestParam(required = false) String q,
                       @RequestParam(defaultValue = "0") int page,
                       Model model) {
        Set<ReceivedStatus> statuses = TABS.getOrDefault(tab, TABS.get("in-hand"));
        Page<ReceivedCheque> cheques = chequeService.search(statuses, partyId, from, to, q, page);
        CompanySettings settings = chequeService.settings();
        Map<Long, ReceivedChequeService.Expiry> expiry = new HashMap<>();
        cheques.forEach(c -> expiry.put(c.getId(), chequeService.expiry(c, settings)));
        model.addAttribute("cheques", cheques);
        model.addAttribute("expiry", expiry);
        model.addAttribute("tab", tab);
        model.addAttribute("partyId", partyId);
        model.addAttribute("from", from);
        model.addAttribute("to", to);
        model.addAttribute("q", q);
        model.addAttribute("customers", partyService.selectable(PartyType.CUSTOMER));
        return "received/list";
    }

    // ---- entry ---------------------------------------------------------------------------------

    @GetMapping("/new")
    @PreAuthorize(MANAGE)
    public String newForm(@RequestParam(required = false) Long partyId,
                          @RequestParam(required = false) Long replaces,
                          @RequestParam(required = false) Long invoiceId,
                          Model model, RedirectAttributes redirect) {
        ChequeForm form = new ChequeForm();
        form.setPartyId(partyId);
        form.setReplacesId(replaces);
        form.setReceivedDate(LocalDate.now(clock));
        form.setChequeDate(LocalDate.now(clock));
        form.setBranchId(CurrentUser.get().getHomeBranchId());
        if (invoiceId != null) {
            // "Receive cheque" on an invoice page: customer, branch, amount and the invoice line filled in
            OpenItem invoice = openItemService.get(invoiceId);
            if (invoice.getItemType() != OpenItemType.INVOICE || invoice.getOutstanding().signum() <= 0
                    || invoice.getStatus() == OpenItemStatus.CANCELLED) {
                redirect.addFlashAttribute("errorMessage", "Invoice " + invoice.getNumber() + " has nothing left to receive.");
                return "redirect:/setup/invoices/" + invoiceId;
            }
            form.setPartyId(invoice.getParty().getId());
            form.setBranchId(invoice.getBranchId());
            form.setAmount(invoice.getOutstanding());
            form.setNarration("Against invoice " + invoice.getNumber());
        }
        form.setAllocations(chequeService.allocationLines(form.getPartyId()));
        if (invoiceId != null) {
            form.getAllocations().stream().filter(a -> invoiceId.equals(a.getOpenItemId()))
                    .forEach(a -> a.setAmount(a.getOutstanding()));
        }
        model.addAttribute("form", form);
        return showForm(model);
    }

    @PostMapping
    public String create(@Valid @ModelAttribute("form") ChequeForm form, BindingResult binding,
                         @RequestParam(value = "scan", required = false) MultipartFile scan, Model model,
                         RedirectAttributes redirect) {
        if (!binding.hasErrors()) {
            try {
                ReceivedCheque c = chequeService.create(form);
                if (scan != null && !scan.isEmpty()) {
                    try {
                        attachmentService.upload(ReceivedCheque.RECORD_TYPE, c.getId(), AttachmentCategory.CHEQUE_SCAN,
                                "Scanned at entry", scan);
                        redirect.addFlashAttribute("successMessage", "Cheque " + c.getChequeNumber() + " recorded with its scan.");
                    } catch (BusinessException ex) {
                        redirect.addFlashAttribute("errorMessage", "Cheque " + c.getChequeNumber()
                                + " recorded, but the scan was not attached: " + ex.getMessage());
                    }
                } else {
                    redirect.addFlashAttribute("successMessage", "Cheque " + c.getChequeNumber() + " recorded. You can attach its scan below.");
                }
                return "redirect:/received/" + c.getId();
            } catch (BusinessException ex) {
                binding.reject("cheque", ex.getMessage());
            }
        }
        return showForm(model);
    }

    @GetMapping("/bulk")
    @PreAuthorize(MANAGE)
    public String bulkForm(Model model) {
        BulkChequeForm form = new BulkChequeForm();
        form.setReceivedDate(LocalDate.now(clock));
        form.setFirstDate(LocalDate.now(clock).plusMonths(1).withDayOfMonth(1));
        form.setBranchId(CurrentUser.get().getHomeBranchId());
        model.addAttribute("form", form);
        return showBulkForm(model);
    }

    @PostMapping("/bulk")
    public String bulkCreate(@Valid @ModelAttribute("form") BulkChequeForm form, BindingResult binding, Model model,
                             RedirectAttributes redirect) {
        if (!binding.hasErrors()) {
            try {
                List<ReceivedCheque> created = chequeService.createSeries(form);
                redirect.addFlashAttribute("successMessage", created.size() + " cheques recorded ("
                        + created.get(0).getChequeNumber() + " to " + created.get(created.size() - 1).getChequeNumber()
                        + "). Print this acknowledgement for the customer.");
                // straight to the acknowledgement the customer gets for their post-dated cheques
                return "redirect:/received/acknowledgement?partyId=" + form.getPartyId() + "&date=" + form.getReceivedDate();
            } catch (BusinessException ex) {
                binding.reject("cheque", ex.getMessage());
            }
        }
        return showBulkForm(model);
    }

    // ---- scan (OCR) ----------------------------------------------------------------------------

    /** Reads the MICR line of a cheque picture and returns the fields to fill in. */
    @PostMapping("/scan")
    @PreAuthorize(MANAGE)
    @ResponseBody
    public ResponseEntity<?> scan(@RequestParam("file") MultipartFile file) {
        if (!scanService.enabled()) {
            return ResponseEntity.notFound().build();
        }
        try {
            return ResponseEntity.ok(scanService.read(file));
        } catch (BusinessException ex) {
            return ResponseEntity.unprocessableEntity().body(Map.of("message", ex.getMessage()));
        }
    }

    /** Compares a saved cheque with the MICR line of one of its attached scans. */
    @PostMapping("/{id}/scan-check/{attachmentId}")
    public String scanCheck(@PathVariable Long id, @PathVariable Long attachmentId, RedirectAttributes redirect) {
        try {
            List<ChequeScanService.CheckLine> lines = scanService.check(id, attachmentId);
            List<String> differs = lines.stream().filter(l -> !l.matches())
                    .map(l -> l.field().toLowerCase() + " (recorded " + l.recorded() + ", scan "
                            + (l.scanned() == null ? "not read" : l.scanned()) + ")")
                    .toList();
            if (differs.isEmpty()) {
                redirect.addFlashAttribute("successMessage", "The scan matches: cheque number, routing number and account number.");
            } else {
                redirect.addFlashAttribute("errorMessage", "The scan does not match the record: " + String.join("; ", differs)
                        + ". Check the cheque, or rescan it if the picture was unclear.");
            }
        } catch (BusinessException ex) {
            redirect.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/received/" + id;
    }

    // ---- documents for the customer ------------------------------------------------------------

    /**
     * Cheque acknowledgement: every cheque received from one customer on one day (a single cheque or a series of
     * post-dated cheques), accepted subject to encashment. Not a money receipt.
     */
    @GetMapping("/acknowledgement")
    public String acknowledgement(@RequestParam Long partyId,
                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date, Model model) {
        List<ReceivedCheque> cheques = chequeService.receivedOn(partyId, date);
        if (cheques.isEmpty()) {
            throw new com.chequetrack.common.exception.NotFoundException("Cheques of this customer received on", date);
        }
        BigDecimal total = cheques.stream().map(ReceivedCheque::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        model.addAttribute("cheques", cheques);
        model.addAttribute("party", cheques.get(0).getParty());
        model.addAttribute("date", date);
        model.addAttribute("total", total);
        model.addAttribute("totalWords", AmountInWords.taka(total));
        model.addAttribute("ackNumber", "ACK-" + cheques.get(0).getParty().getCode() + "-" + date.toString().replace("-", ""));
        model.addAttribute("company", companyService.current());
        model.addAttribute("today", LocalDate.now(clock));
        return "received/acknowledgement";
    }

    /** Money receipt of a cleared cheque, with the invoices it settled. */
    @GetMapping("/{id}/receipt")
    public String receipt(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        ReceivedCheque c = chequeService.get(id);
        if (c.getReceipt() == null) {
            redirect.addFlashAttribute("errorMessage", "A money receipt is made when the cheque clears. Print the cheque acknowledgement instead.");
            return "redirect:/received/" + id;
        }
        model.addAttribute("c", c);
        model.addAttribute("r", c.getReceipt());
        model.addAttribute("words", AmountInWords.taka(c.getReceipt().getAmount()));
        model.addAttribute("company", companyService.current());
        return "received/receipt";
    }

    // ---- one cheque ----------------------------------------------------------------------------

    @GetMapping("/{id}")
    public String view(@PathVariable Long id, Model model) {
        ReceivedCheque c = chequeService.get(id);
        model.addAttribute("c", c);
        model.addAttribute("expiry", chequeService.expiry(c, chequeService.settings()));
        model.addAttribute("actions", transitionService.availableActions(ReceivedCheque.RECORD_TYPE, c.lifecycleStatus()));
        Map<String, List<Reason>> reasons = new HashMap<>();
        REASON_LISTS.forEach((action, type) -> reasons.put(action, reasonService.active(type)));
        model.addAttribute("reasons", reasons);
        model.addAttribute("machine", ChequeLifecycles.RECEIVED);
        model.addAttribute("today", LocalDate.now(clock));
        model.addAttribute("approvals", approvalService.forRecord(ReceivedCheque.RECORD_TYPE, id));
        model.addAttribute("statusHistory", auditQueryService.statusHistory(ReceivedCheque.RECORD_TYPE, id));
        model.addAttribute("auditEntries", auditQueryService.recentForEntity(ReceivedCheque.RECORD_TYPE, id, 50));
        model.addAttribute("attachments", attachmentService.list(ReceivedCheque.RECORD_TYPE, id));
        model.addAttribute("categories", AttachmentCategory.values());
        model.addAttribute("canManage", CurrentUser.get().hasPermission(ReceivedPermissions.RECEIVED_MANAGE));
        model.addAttribute("ocrEnabled", scanService.enabled());
        return "received/view";
    }

    /** Any status change: the engine decides whether it is allowed and whether it needs approval. */
    @PostMapping("/{id}/action/{action}")
    public String action(@PathVariable Long id, @PathVariable String action,
                         @RequestParam(required = false) Long reasonId,
                         @RequestParam(required = false) String note,
                         @RequestParam(required = false) String date,
                         @RequestParam(required = false) String bankCharge,
                         RedirectAttributes redirect) {
        if ("DEPOSIT".equals(action)) {
            return "redirect:/received/deposits/new?chequeId=" + id;
        }
        try {
            String reason = reasonText(action, reasonId, note);
            Map<String, Object> payload = new HashMap<>();
            if (date != null && !date.isBlank()) {
                payload.put(ReceivedChequeLifecycle.PAYLOAD_DATE, date);
            }
            if (bankCharge != null && !bankCharge.isBlank()) {
                payload.put(ReceivedChequeLifecycle.PAYLOAD_CHARGE, bankCharge);
            }
            TransitionOutcome outcome = transitionService.request(ReceivedCheque.RECORD_TYPE, id, action,
                    TransitionInput.of(reason, payload));
            redirect.addFlashAttribute("successMessage", outcome.message());
            if (outcome.done() && "REPLACE".equals(action)) {
                return "redirect:/received/new?replaces=" + id + "&partyId=" + chequeService.get(id).getParty().getId();
            }
        } catch (BusinessException ex) {
            redirect.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/received/" + id;
    }

    // ---- helpers -------------------------------------------------------------------------------

    private String reasonText(String action, Long reasonId, String note) {
        String extra = note == null || note.isBlank() ? null : note.trim();
        if (reasonId == null) {
            return extra;
        }
        Reason reason = reasonService.get(reasonId);
        ReasonType expected = REASON_LISTS.get(action);
        if (expected == null || reason.getReasonType() != expected || !reason.isActive()) {
            throw new BusinessException("Choose a valid reason.");
        }
        return extra == null ? reason.getDescription() : reason.getDescription() + " – " + extra;
    }

    private String showForm(Model model) {
        model.addAttribute("customers", partyService.selectable(PartyType.CUSTOMER));
        model.addAttribute("bankBranches", bankService.selectableBranches());
        model.addAttribute("branches", branchScope.selectableBranches());
        model.addAttribute("types", ChequeType.values());
        model.addAttribute("ocrEnabled", scanService.enabled());
        return "received/form";
    }

    private String showBulkForm(Model model) {
        model.addAttribute("customers", partyService.selectable(PartyType.CUSTOMER));
        model.addAttribute("bankBranches", bankService.selectableBranches());
        model.addAttribute("branches", branchScope.selectableBranches());
        model.addAttribute("ocrEnabled", scanService.enabled());
        return "received/bulk";
    }
}
