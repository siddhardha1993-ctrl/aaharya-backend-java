package com.aaharya.catalogservice;
import java.time.*;
import java.util.*;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
@RestController
class SitemapController {
    private final JdbcTemplate db;
    private final String base;
    SitemapController(JdbcTemplate db,@Value("$" + "{STORE_URL:https://vastramira.store}") String base) {
        this.db=db; this.base=base.replaceAll("/+$","");
    }
    static String escape(String s) {
        return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;").replace("'","&apos;");
    }
    void url(StringBuilder b,String path,String date,String frequency,String priority) {
        b.append("\n<url><loc>").append(escape(base+path)).append("</loc><lastmod>").append(date)
            .append("</lastmod><changefreq>").append(frequency).append("</changefreq><priority>").append(priority).append("</priority></url>");
    }
    @GetMapping(value="/sitemap.xml",produces=MediaType.APPLICATION_XML_VALUE)
    ResponseEntity<String> sitemap() {
        var b=new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">");
        String today=LocalDate.now(ZoneOffset.UTC).toString();
        url(b,"/",today,"daily","1.0"); url(b,"/products",today,"daily","0.9");
        url(b,"/about-us",today,"monthly","0.7"); url(b,"/privacy-policy",today,"monthly","0.5");
        for (var r:db.queryForList("select id,slug from catalog_entries where kind='category' and active")) {
            String key=Objects.toString(r.get("slug"),r.get("id").toString());
            url(b,"/products?category="+URLEncoder.encode(key,StandardCharsets.UTF_8).replace("+","%20"),today,"weekly","0.8");
        }
        for (var r:db.queryForList("""
            select id,seller_id,(updated_at at time zone 'UTC')::date as modified from catalog_entries
            where kind='product' and active and (approval='approved' or approval is null)
            """)) url(b,"/product/"+r.get("id"),r.get("modified").toString(),"weekly","0.8");
        for (var r:db.queryForList("""
            select seller_id,max((updated_at at time zone 'UTC')::date) as modified from catalog_entries
            where kind='product' and active and (approval='approved' or approval is null) and seller_id is not null group by seller_id
            """)) url(b,"/vendor/"+r.get("seller_id"),r.get("modified").toString(),"weekly","0.7");
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofMinutes(30)).cachePublic()).body(b.append("\n</urlset>\n").toString());
    }
}
