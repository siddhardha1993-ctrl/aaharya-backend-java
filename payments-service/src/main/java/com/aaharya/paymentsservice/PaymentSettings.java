package com.aaharya.paymentsservice;

import jakarta.persistence.*;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity @Table(name="payment_settings")
class PaymentSettings {
    @Id Integer id;
    @JdbcTypeCode(SqlTypes.JSON) @Column(columnDefinition="jsonb") Map<String,Object> data;
    @Version long version;
}
