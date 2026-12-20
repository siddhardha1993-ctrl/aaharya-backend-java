package com.aaharya.ordersservice;

import jakarta.validation.Valid;
import java.util.*;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
class BillingController {
    private final BillingService billing;
    private final BillingPdfRenderer pdfRenderer;
    BillingController(BillingService billing, BillingPdfRenderer pdfRenderer) { this.billing=billing; this.pdfRenderer=pdfRenderer; }
    @GetMapping("/orders/{id}/invoice") Map<String,Object> orderInvoice(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return billing.invoiceForOrder(id,jwt); }
    @GetMapping("/invoices/{id}") Map<String,Object> invoice(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return billing.getInvoice(id,jwt); }
    @GetMapping("/orders/{id}/invoice/download") ResponseEntity<byte[]> downloadOrderInvoice(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return pdf("invoice-"+id.substring(Math.max(0,id.length()-8))+".pdf",billing.invoiceForOrder(id,jwt)); }
    @GetMapping("/invoices/{id}/download") ResponseEntity<byte[]> downloadInvoice(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return pdf("invoice-"+id.substring(Math.max(0,id.length()-8))+".pdf",billing.getInvoice(id,jwt)); }
    @PostMapping("/orders/{id}/returns") @ResponseStatus(HttpStatus.CREATED) Map<String,Object> createReturn(@PathVariable String id,@Valid @RequestBody BillingRequests.CreateReturn request,@AuthenticationPrincipal Jwt jwt) { return billing.createReturn(id,request,jwt); }
    @GetMapping("/orders/{id}/returns") List<Map<String,Object>> orderReturns(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return billing.listReturns(jwt,null,id); }
    @GetMapping("/returns") List<Map<String,Object>> returns(@RequestParam(required=false) String status,@RequestParam(required=false) String orderId,@AuthenticationPrincipal Jwt jwt) { return billing.listReturns(jwt,status,orderId); }
    @GetMapping("/returns/{id}") Map<String,Object> returnById(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return billing.getReturn(id,jwt); }
    @PatchMapping("/returns/{id}/cancel") Map<String,Object> cancelReturn(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return billing.transitionReturn(id,"cancel",null,null,jwt); }
    @PatchMapping("/returns/{id}/approve") Map<String,Object> approveReturn(@PathVariable String id,@RequestBody(required=false) BillingRequests.Review body,@AuthenticationPrincipal Jwt jwt) { return billing.transitionReturn(id,"approve",body==null?null:body.note(),null,jwt); }
    @PatchMapping("/returns/{id}/reject") Map<String,Object> rejectReturn(@PathVariable String id,@RequestBody(required=false) BillingRequests.Review body,@AuthenticationPrincipal Jwt jwt) { return billing.transitionReturn(id,"reject",body==null?null:body.note(),null,jwt); }
    @PatchMapping("/returns/{id}/received") Map<String,Object> receiveReturn(@PathVariable String id,@RequestBody(required=false) BillingRequests.Receive body,@AuthenticationPrincipal Jwt jwt) { return billing.transitionReturn(id,"received",body==null?null:body.note(),body==null?null:body.condition(),jwt); }
    @PostMapping("/returns/{id}/refund") Map<String,Object> refundReturn(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return billing.processRefund(id,jwt); }
    @GetMapping("/orders/{id}/credit-notes") List<Map<String,Object>> orderCreditNotes(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return billing.listCreditNotes(id,jwt); }
    @GetMapping("/orders/{id}/credit-note") Map<String,Object> orderCreditNote(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { var notes=billing.listCreditNotes(id,jwt); return notes.isEmpty()?null:notes.getFirst(); }
    @GetMapping("/credit-notes/{id}") Map<String,Object> creditNote(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return billing.getCreditNote(id,jwt); }
    @GetMapping("/orders/{id}/credit-notes/download") ResponseEntity<byte[]> downloadOrderCreditNote(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { var notes=billing.listCreditNotes(id,jwt); if(notes.isEmpty()) throw new com.aaharya.security.ApiError(404,"Not Found","No credit note has been issued for this order yet"); return pdf("credit-note-"+id.substring(Math.max(0,id.length()-8))+".pdf",notes.getFirst()); }
    @GetMapping("/credit-notes/{id}/download") ResponseEntity<byte[]> downloadCreditNote(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return pdf("credit-note-"+id.substring(Math.max(0,id.length()-8))+".pdf",billing.getCreditNote(id,jwt)); }
    @GetMapping("/orders/{id}/status-history") List<Map<String,Object>> history(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return billing.history(id,jwt); }

    private ResponseEntity<byte[]> pdf(String filename,Map<String,Object> model) {
        byte[] bytes=pdfRenderer.render(model);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).contentLength(bytes.length)
            .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=\""+filename+"\"")
            .header(HttpHeaders.CACHE_CONTROL,"no-store").body(bytes);
    }
}
