package com.aaharya.catalogservice;

import com.aaharya.security.ApiError;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
    "eureka.client.enabled=false","spring.cloud.discovery.enabled=false","spring.rabbitmq.listener.simple.auto-startup=false",
    "app.jwt-secret=integration-test-secret-with-at-least-32-bytes",
    "app.service-token=integration-test-service-token-with-at-least-32-bytes","app.auth-mock=true",
    "app.cashfree.app-id=","app.cashfree.secret=","app.cashfree.env=sandbox","app.cashfree.notify-url=","app.cashfree.return-url=",
    "app.billing-home-state=Telangana","app.google-client-id=","app.firebase-project-id=",
    "app.msg91.auth-key=","app.msg91.number=","app.msg91.template="
})
class MigrationIT {
    @Container static final PostgreSQLContainer POSTGRES=new PostgreSQLContainer("postgres:17-alpine");
    @DynamicPropertySource static void database(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url",POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username",POSTGRES::getUsername);
        r.add("spring.datasource.password",POSTGRES::getPassword);
    }
    @Autowired CatalogService catalog;
    @Autowired InventoryService inventory;
    @Autowired ReviewService reviews;
    @Autowired org.springframework.jdbc.core.JdbcTemplate db;
    @Autowired SitemapController sitemap;
    @Test void concurrentReservationsCannotOversell() throws Exception {
        var admin=org.springframework.security.oauth2.jwt.Jwt.withTokenValue("test").header("alg","HS256")
            .subject("000000000000000000000001").claim("role","admin").build();
        var category=catalog.saveTaxonomy("category",null,Map.of("name","Saree"),admin);
        var product=catalog.saveProduct(null,Map.of("name","Test saree","category",category.get("_id"),"price",100,"stock",1),admin);
        String id=product.get("_id").toString();
        var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var tasks=List.<java.util.concurrent.Callable<Boolean>>of(
                () -> reserve("first",id), () -> reserve("second",id));
            var results=pool.invokeAll(tasks);
            int success=0; for (var r:results) if (r.get()) success++;
            assertEquals(1,success);
        } finally { pool.shutdownNow(); }
    }
    boolean reserve(String key,String id) {
        try { inventory.reserve(key,List.of(Map.of("product",id,"quantity",1))); return true; }
        catch (ApiError e) { return false; }
    }
    @Test void reviewSummaryAndSitemapUsePublicCatalogData() {
        var admin=org.springframework.security.oauth2.jwt.Jwt.withTokenValue("test").header("alg","HS256")
            .subject("000000000000000000000001").claim("role","admin").build();
        var category=catalog.saveTaxonomy("category",null,Map.<String,Object>of("name","Reviews"),admin);
        var product=catalog.saveProduct(null,Map.<String,Object>of("name","Review saree","category",category.get("_id"),"price",100,"stock",4),admin);
        String productId=product.get("_id").toString();
        db.update("insert into product_reviews(id,product_id,user_id,order_id,rating,images) values (?,?,?,?,?,cast(? as jsonb))",
            "000000000000000000000011",productId,"000000000000000000000001","000000000000000000000002",5,"[]");
        db.update("insert into product_reviews(id,product_id,user_id,order_id,rating,images) values (?,?,?,?,?,cast(? as jsonb))",
            "000000000000000000000012",productId,"000000000000000000000003","000000000000000000000004",3,"[]");
        reviews.refresh(productId);
        var summary=reviews.summary(productId);
        assertEquals(4.0,summary.get("averageRating"));
        assertEquals(2L,summary.get("totalReviews"));
        String xml=sitemap.sitemap().getBody();
        assertTrue(xml.contains("/product/"+productId));
        assertTrue(xml.contains("Review saree") == false);
    }
}
