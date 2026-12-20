package com.aaharya.identityservice;

import com.aaharya.security.ApiError;
import java.time.Instant;
import java.util.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/consent")
class ConsentController {
    private final JdbcTemplate db;
    ConsentController(JdbcTemplate db) { this.db=db; }
    record Record(@NotBlank String clientId,@NotBlank String policyVersion,boolean accepted,String platform) {}
    @PostMapping
    Map<String,Object> record(@Valid @RequestBody Record dto,@AuthenticationPrincipal Jwt jwt,HttpServletRequest request) {
        if (!dto.accepted()) throw ApiError.bad("Privacy policy must be accepted.");
        String id=Ids.create(),version=dto.policyVersion().trim();
        Instant now=Instant.now();
        String ip=request.getRemoteAddr(),agent=request.getHeader("User-Agent");
        db.update("insert into consent_records(id,user_id,client_id,policy_version,accepted,accepted_at,platform,ip_address,user_agent) values (?,?,?,?,true,?,?,?,?)",
            id,jwt==null ? null : jwt.getSubject(),dto.clientId().trim(),version,java.sql.Timestamp.from(now),
            dto.platform()==null || dto.platform().isBlank() ? "web" : dto.platform().trim(),ip,
            agent==null ? null : agent.substring(0,Math.min(512,agent.length())));
        return Map.of("accepted",true,"policyVersion",version,"acceptedAt",now,"recordId",id);
    }
    @GetMapping("/status")
    Map<String,Object> status(@RequestParam(defaultValue="") String policyVersion,@RequestParam(required=false) String clientId,
                              @AuthenticationPrincipal Jwt jwt) {
        String version=policyVersion.trim();
        List<Map<String,Object>> rows=jwt==null ? List.of() : db.queryForList(
            "select id,accepted_at,user_id from consent_records where user_id=? and policy_version=? and accepted order by accepted_at desc limit 1",
            jwt.getSubject(),version);
        if (rows.isEmpty() && clientId!=null && !clientId.isBlank())
            rows=db.queryForList("select id,accepted_at,user_id from consent_records where client_id=? and policy_version=? and accepted order by accepted_at desc limit 1",clientId.trim(),version);
        if (!rows.isEmpty()) {
            var r=rows.getFirst();
            if (jwt!=null && r.get("user_id")==null) db.update("update consent_records set user_id=? where id=? and user_id is null",jwt.getSubject(),r.get("id"));
            return Map.of("accepted",true,"policyVersion",version,"acceptedAt",r.get("accepted_at"));
        }
        var result=new LinkedHashMap<String,Object>(); result.put("accepted",false); result.put("policyVersion",version); result.put("acceptedAt",null); return result;
    }
    @GetMapping("/records")
    Map<String,Object> records(@RequestParam(defaultValue="50") int limit,@RequestParam(defaultValue="0") int skip,@AuthenticationPrincipal Jwt jwt) {
        if (!Set.of("admin","superadmin").contains(Objects.toString(jwt.getClaimAsString("role"),""))) throw ApiError.forbidden("Access denied");
        var rows=db.queryForList("select id as \"_id\",user_id as \"userId\",client_id as \"clientId\",policy_version as \"policyVersion\",accepted_at as \"acceptedAt\",ip_address as \"ipAddress\",user_agent as \"userAgent\",accepted,platform from consent_records order by accepted_at desc limit ? offset ?",
            Math.min(200,Math.max(1,limit)),Math.max(0,skip));
        return Map.of("records",rows,"total",db.queryForObject("select count(*) from consent_records",Long.class));
    }
}
