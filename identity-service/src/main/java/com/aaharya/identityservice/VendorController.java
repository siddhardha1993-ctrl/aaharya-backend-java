package com.aaharya.identityservice;

import com.aaharya.security.ApiError;
import java.security.SecureRandom;
import java.util.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/superadmin/vendors")
class VendorController {
    private final UserRepository users;
    private final BCryptPasswordEncoder passwords;
    private final JdbcTemplate db;
    private final tools.jackson.databind.ObjectMapper json;
    private final SecureRandom random=new SecureRandom();
    static final List<String> PERMISSIONS=List.of("catalog:read","catalog:write","inventory:manage","orders:read","orders:manage","coupons:read","coupons:write","analytics:read");
    static final List<String> DEFAULTS=PERMISSIONS.subList(0,5);
    VendorController(UserRepository users,BCryptPasswordEncoder passwords,JdbcTemplate db,tools.jackson.databind.ObjectMapper json) { this.users=users; this.passwords=passwords; this.db=db; this.json=json; }
    record Create(@NotNull @Size(max=120) String ownerName,@NotNull @Size(max=160) String storeName,
        @NotNull @Email String email,String phone,@Size(max=500) String storeDescription,@Size(max=500) String address,
        @Size(max=30) String gstin,@Min(1) Integer returnWindowDays,List<@Email String> googleEmails,List<String> permissions) {}
    record Update(@Size(max=120) String ownerName,@Size(max=160) String storeName,@Email String email,String phone,
        @Size(max=500) String storeDescription,@Size(max=500) String address,@Size(max=30) String gstin,
        @Min(1) Integer returnWindowDays,List<@Email String> googleEmails,List<String> permissions,Boolean isActive) {}
    private void superadmin(Jwt jwt) {
        if (!"superadmin".equals(jwt.getClaimAsString("role"))) throw ApiError.forbidden("Access denied");
    }
    private List<String> permissions(List<String> p) {
        if (p==null || p.isEmpty()) return new ArrayList<>(DEFAULTS);
        if (!PERMISSIONS.containsAll(p)) throw ApiError.bad("Unsupported vendor permissions");
        return p.stream().distinct().toList();
    }
    private List<String> emails(List<String> values) {
        return values==null ? List.of() : values.stream().map(s -> s.trim().toLowerCase(Locale.ROOT)).filter(s -> !s.isEmpty()).distinct().toList();
    }
    private void lock() { db.query("select pg_advisory_xact_lock(hashtext('vendor-management'))",rs -> {}); }
    private void checkEmails(List<String> list,String exclude) {
        for (String email:list) {
            String encoded=json.writeValueAsString(List.of(email));
            var found=users.findGoogle(email,encoded);
            if (found.isPresent() && !Objects.equals(found.get().id,exclude))
                throw ApiError.conflict("One of the Google login emails is already assigned to another account.");
        }
    }
    private String temporary() {
        byte[] bytes=new byte[12]; random.nextBytes(bytes);
        return "Aa1!"+Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
    private Map<String,Object> view(User u) {
        return AuthService.fields("id",u.id,"ownerName",u.name,"storeName",u.storeName,"storeDescription",u.storeDescription,
            "address",u.address,"gstin",u.gstin,"returnWindowDays",u.returnWindowDays,"email",u.email,"googleEmails",u.googleEmails,
            "phone",u.phone,"permissions",u.permissions,"isActive",u.isActive,"mustChangePassword",u.mustChangePassword,
            "createdAt",u.createdAt,"updatedAt",u.updatedAt);
    }
    private User vendor(String id) {
        User u=users.findById(id).orElseThrow(() -> new ApiError(404,"Not Found","Vendor not found"));
        if (!"seller".equals(u.role)) throw new ApiError(404,"Not Found","Vendor not found");
        return u;
    }
    @GetMapping("/permissions") List<String> permissions(@AuthenticationPrincipal Jwt jwt) { superadmin(jwt); return PERMISSIONS; }
    @GetMapping @Transactional(readOnly=true)
    List<Map<String,Object>> list(@AuthenticationPrincipal Jwt jwt) {
        superadmin(jwt);
        return users.findAll().stream().filter(u -> "seller".equals(u.role)).sorted(Comparator.comparing((User u)->u.createdAt).reversed()).map(this::view).toList();
    }
    @PostMapping @ResponseStatus(HttpStatus.CREATED) @Transactional
    Map<String,Object> create(@Valid @RequestBody Create dto,@AuthenticationPrincipal Jwt jwt) {
        superadmin(jwt); lock();
        String email=dto.email().trim().toLowerCase(Locale.ROOT);
        if (users.findByEmail(email).isPresent()) throw ApiError.conflict("This email address is already in use. Use a different email address.");
        if (dto.phone()!=null && users.findByPhone(dto.phone().trim()).isPresent()) throw ApiError.conflict("This phone number is already in use.");
        checkEmails(emails(dto.googleEmails()),null);
        User u=new User(); u.email=email; u.name=dto.ownerName().trim(); u.storeName=dto.storeName().trim(); u.role="seller";
        u.phone=dto.phone()==null || dto.phone().isBlank() ? null : dto.phone().trim();
        u.storeDescription=dto.storeDescription(); u.address=dto.address(); u.gstin=dto.gstin()==null ? null : dto.gstin().trim().toUpperCase(Locale.ROOT);
        u.returnWindowDays=dto.returnWindowDays(); u.googleEmails=new ArrayList<>(emails(dto.googleEmails()));
        u.permissions=new ArrayList<>(permissions(dto.permissions())); u.mustChangePassword=true;
        String password=temporary(); u.password=passwords.encode(password); users.saveAndFlush(u);
        return Map.of("vendor",view(u),"temporaryPassword",password);
    }
    @PatchMapping("/{id}") @Transactional
    Map<String,Object> update(@PathVariable String id,@Valid @RequestBody Update dto,@AuthenticationPrincipal Jwt jwt) {
        superadmin(jwt); lock(); User u=vendor(id);
        if (dto.ownerName()!=null) u.name=dto.ownerName().trim();
        if (dto.storeName()!=null) u.storeName=dto.storeName().trim();
        if (dto.storeDescription()!=null) u.storeDescription=dto.storeDescription().trim();
        if (dto.address()!=null) u.address=dto.address().trim();
        if (dto.gstin()!=null) u.gstin=dto.gstin().trim().toUpperCase(Locale.ROOT);
        if (dto.returnWindowDays()!=null) u.returnWindowDays=dto.returnWindowDays();
        if (dto.phone()!=null) u.phone=dto.phone().isBlank() ? null : dto.phone().trim();
        if (dto.email()!=null) {
            String e=dto.email().trim().toLowerCase(Locale.ROOT);
            if (users.findByEmail(e).filter(x -> !x.id.equals(id)).isPresent()) throw ApiError.conflict("This email address is already in use by another account.");
            u.email=e;
        }
        if (dto.googleEmails()!=null) { var e=emails(dto.googleEmails()); checkEmails(e,id); u.googleEmails=new ArrayList<>(e); }
        if (dto.isActive()!=null) u.isActive=dto.isActive();
        if (dto.permissions()!=null) u.permissions=new ArrayList<>(permissions(dto.permissions()));
        users.flush(); return view(u);
    }
    @PostMapping("/{id}/reset-credentials") @ResponseStatus(HttpStatus.CREATED) @Transactional
    Map<String,Object> reset(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) {
        superadmin(jwt); User u=vendor(id); String password=temporary(); u.password=passwords.encode(password);
        u.mustChangePassword=true; users.flush(); return Map.of("vendor",view(u),"temporaryPassword",password);
    }
}
