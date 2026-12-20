package com.aaharya.paymentsservice;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class PaymentWebhookRefundTest {
    private final PaymentStore store=mock(PaymentStore.class);
    private final CashfreeClient cashfree=mock(CashfreeClient.class);
    private final OrderClient orders=mock(OrderClient.class);
    private final ObjectMapper json=new ObjectMapper();
    private final PaymentService service=new PaymentService(store,cashfree,orders,json,"service-token");

    @Test void settledCashfreeRefundWebhookUpdatesItsOrder() {
        var transaction=new PaymentTransaction(); transaction.gatewayId="cf_order_17"; transaction.orderId="0123456789abcdef01234567";
        when(cashfree.signature(any(),eq("1700000000"),eq("signature"))).thenReturn(true);
        when(store.findIfPresent("cf_order_17")).thenReturn(Optional.of(transaction));
        byte[] body=json.writeValueAsBytes(Map.of("type","REFUND_STATUS_WEBHOOK","data",Map.of("refund",Map.of(
            "order_id","cf_order_17","refund_id","ret_4","cf_refund_id","cf_ref_4","refund_status","SUCCESS","refund_amount",25.00))));

        Map<String,Object> response=service.webhook(body,"1700000000","signature");

        assertEquals("SUCCESS",response.get("status"));
        verify(store).refundRecord(eq("ret_4"),eq("cf_order_17"),eq(new BigDecimal("25.00")),eq("SUCCESS"),anyMap());
        verify(orders).refundUpdate(argThat(update -> "0123456789abcdef01234567".equals(update.get("orderId")) && Boolean.TRUE.equals(update.get("markRefunded"))),eq("service-token"));
    }

    @Test void repeatedRefundIdReturnsStoredResultWithoutCallingCashfreeAgain() {
        var transaction=new PaymentTransaction(); transaction.gatewayId="cf_order_8"; transaction.orderId="0123456789abcdef01234567";
        transaction.amount=new BigDecimal("100.00"); transaction.status="success";
        when(store.forOrder("0123456789abcdef01234567")).thenReturn(transaction);
        when(store.existingRefund("return_8")).thenReturn(Map.of("gatewayId","cf_order_8","amount",new BigDecimal("20.00"),"status","PENDING","raw",Map.of("refund_status","PENDING")));

        Map<String,Object> result=service.refund(Map.of("orderId",transaction.orderId,"amount",new BigDecimal("20"),"refundId","return_8"));

        assertEquals("PENDING",result.get("status"));
        assertEquals(false,result.get("settled"));
        verify(cashfree,never()).refund(anyString(),anyString(),any(),anyString());
        verify(cashfree,never()).refunds(anyString());
    }
}
