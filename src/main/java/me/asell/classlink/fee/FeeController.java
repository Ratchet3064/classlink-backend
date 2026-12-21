package me.asell.classlink.fee;

import jakarta.validation.Valid;
import java.time.YearMonth;
import java.util.List;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.common.PageResponse;
import me.asell.classlink.fee.dto.CourseFeeSummary;
import me.asell.classlink.fee.dto.GenerateInvoicesRequest;
import me.asell.classlink.fee.dto.GenerateInvoicesResponse;
import me.asell.classlink.fee.dto.InvoiceResponse;
import me.asell.classlink.fee.dto.MyInvoiceResponse;
import me.asell.classlink.fee.dto.PaymentRequest;
import me.asell.classlink.fee.dto.ReceiptResponse;
import me.asell.classlink.fee.dto.WaiveRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Monthly fees: invoices, payments with receipts, and "my fees" for students and parents. */
@RestController
public class FeeController {

    private final InvoiceService invoiceService;
    private final PaymentService paymentService;
    private final MyFeesService myFeesService;

    public FeeController(InvoiceService invoiceService, PaymentService paymentService, MyFeesService myFeesService) {
        this.invoiceService = invoiceService;
        this.paymentService = paymentService;
        this.myFeesService = myFeesService;
    }

    @PostMapping("/api/invoices/generate")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public GenerateInvoicesResponse generate(@Valid @RequestBody GenerateInvoicesRequest request) {
        return new GenerateInvoicesResponse(invoiceService.generateForMonth(request.month()));
    }

    @GetMapping("/api/invoices")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public PageResponse<InvoiceResponse> search(@RequestParam YearMonth month,
                                                @RequestParam(required = false) Long courseId,
                                                @RequestParam(required = false) InvoiceStatus status,
                                                @RequestParam(defaultValue = "") String q,
                                                @RequestParam(defaultValue = "0") int page) {
        return invoiceService.search(month, courseId, status, q, page);
    }

    @GetMapping("/api/invoices/summary")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public List<CourseFeeSummary> summary(@RequestParam YearMonth month) {
        return invoiceService.summary(month);
    }

    @PutMapping("/api/invoices/{id}/waive")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public InvoiceResponse waive(@PathVariable Long id, @Valid @RequestBody WaiveRequest request) {
        return invoiceService.waive(id, request.reason());
    }

    @GetMapping("/api/students/{id}/invoices")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public List<InvoiceResponse> studentInvoices(@PathVariable Long id) {
        return invoiceService.forStudent(id);
    }

    @PostMapping("/api/payments")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    @ResponseStatus(HttpStatus.CREATED)
    public ReceiptResponse pay(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody PaymentRequest request) {
        return paymentService.pay(user, request.studentId(), request.invoiceIds(), request.method());
    }

    @GetMapping("/api/payments/{id}")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public ReceiptResponse receipt(@PathVariable Long id) {
        return paymentService.receipt(id);
    }

    @GetMapping("/api/fees/mine")
    @PreAuthorize("hasAnyRole('STUDENT','PARENT')")
    public List<MyInvoiceResponse> mine(@AuthenticationPrincipal CurrentUser user) {
        return myFeesService.forUser(user);
    }
}
