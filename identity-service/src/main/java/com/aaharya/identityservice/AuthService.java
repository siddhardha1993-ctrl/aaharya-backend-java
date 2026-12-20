package com.aaharya.identityservice;

import com.aaharya.security.ApiError;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
class AuthService {
    private final UserRepository users;
    private final OtpRepository otps;
    private final BCryptPasswordEncoder passwords;
    private final JwtEncoder tokens;
    private final ExternalIdentity external;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final boolean mock;
    private final SecureRandom random = new SecureRandom();
    AuthService(UserRepository users, OtpRepository otps, BCryptPasswordEncoder passwords, JwtEncoder tokens,
        ExternalIdentity external, JdbcTemplate jdbc, ObjectMapper json, @Value("${app.auth-mock}") boolean mock) {
        this.users=users; this.otps=otps; this.passwords=passwords; this.tokens=tokens;
        this.external=external; this.jdbc=jdbc; this.json=json; this.mock=mock;
    }
    private void lock(String key) {
        jdbc.query("select pg_advisory_xact_lock(hashtext(?))", rs -> {}, key);
    }
    static Map<String,Object> fields(Object... pairs) {
        var map = new LinkedHashMap<String,Object>();
        for (int i=0;i<pairs.length;i+=2) if (pairs[i+1] != null) map.put((String)pairs[i],pairs[i+1]);
        return map;
    }
    private String token(User u, boolean phone, boolean permissions) {
        Instant now = Instant.now();
        var b = JwtClaimsSet.builder().subject(u.id).issuedAt(now).expiresAt(now.plus(7, ChronoUnit.DAYS))
            .claim("role",u.role);
        if (u.email != null) b.claim("email",u.email);
        if (phone && u.phone != null) b.claim("phone",u.phone);
        if (permissions) b.claim("permissions",u.permissions == null ? List.of() : u.permissions);
        return tokens.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), b.build())).getTokenValue();
    }
    @Transactional
    Map<String,Object> login(AuthRequests.Login dto) {
        User u = users.findByEmail(dto.email()).orElseThrow(() -> ApiError.unauthorized("Invalid credentials"));
        if (!u.isActive) throw ApiError.unauthorized("This vendor account has been deactivated");
        if (u.password == null) throw ApiError.unauthorized("Invalid credentials");
        boolean valid;
        if (u.password.startsWith("$2")) {
            String hash = u.password.startsWith("$2y$") ? u.password : u.password;
            valid = passwords.matches(dto.password(), hash);
        } else {
            valid = MessageDigest.isEqual(u.password.getBytes(StandardCharsets.UTF_8),dto.password().getBytes(StandardCharsets.UTF_8));
            if (valid) u.password = passwords.encode(dto.password());
        }
        if (!valid) throw ApiError.unauthorized("Invalid credentials");
        return fields("message","Login successful","user",fields("id",u.id,"email",u.email,"name",u.name,
            "role",u.role,"storeName",u.storeName,"permissions",u.permissions),"token",token(u,false,true));
    }
    @Transactional
    Map<String,Object> signup(AuthRequests.Signup dto, String role) {
        lock("email:" + dto.email());
        if (users.findByEmail(dto.email()).isPresent()) throw ApiError.conflict("User already exists");
        User u = new User(); u.email=dto.email(); u.password=passwords.encode(dto.password());
        u.name=dto.name(); u.phone=dto.phone(); u.role=role;
        try { users.saveAndFlush(u); } catch (DataIntegrityViolationException e) { throw ApiError.conflict("User already exists"); }
        return fields("message","admin".equals(role) ? "Admin created successfully" : "User registered successfully",
            "user",fields("id",u.id,"email",u.email,"name",u.name,"role",u.role));
    }
    @Transactional
    Map<String,Object> seller(AuthRequests.SellerSignup dto) {
        lock("email:" + dto.email());
        if (users.findByEmail(dto.email()).isPresent()) throw ApiError.conflict("User already exists");
        User u=new User(); u.email=dto.email(); u.password=passwords.encode(dto.password()); u.name=dto.ownerName();
        u.storeName=dto.storeName(); u.phone=dto.phone(); u.role="seller";
        try { users.saveAndFlush(u); } catch (DataIntegrityViolationException e) { throw ApiError.conflict("User already exists"); }
        return fields("message","Seller registered successfully","user",fields("id",u.id,"email",u.email,
            "name",u.name,"storeName",u.storeName,"role",u.role));
    }
    @Transactional(readOnly=true)
    Map<String,Object> profile(String id) {
        User u=users.findById(id).orElseThrow(() -> ApiError.unauthorized("User not found"));
        return fields("id",u.id,"email",u.email,"name",u.name,"phone",u.phone,"role",u.role,
            "storeName",u.storeName,"storeLogo",u.storeLogo,"permissions",u.permissions,"isActive",u.isActive);
    }
    private String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }
    @Transactional
    Map<String,Object> sendOtp(AuthRequests.SendOtp dto) {
        String phone=dto.phone(); lock("otp:"+phone);
        Instant now=Instant.now();
        OtpSession s=otps.findById(phone).orElseGet(OtpSession::new);
        if (s.lastSentAt != null && s.lastSentAt.plusSeconds(30).isAfter(now)) {
            long wait=Math.max(1, (s.lastSentAt.plusSeconds(30).toEpochMilli()-now.toEpochMilli()+999)/1000);
            throw new ApiError(429,"Too Many Requests","Please wait "+wait+"s before requesting another OTP");
        }
        String otp=mock ? "123456" : Integer.toString(100000+random.nextInt(900000));
        String messageId=mock ? null : external.sendOtp(phone,otp);
        s.phone=phone; s.otpHash=hash(otp); s.expiresAt=now.plusSeconds(120); s.lastSentAt=now; s.attempts=0;
        s.whatsappMessageId=messageId; s.whatsappDeliveryStatus=messageId == null ? null : "sent";
        s.whatsappStatusTimestamp=null; s.whatsappFailureCode=null; s.whatsappFailureTitle=null; s.whatsappFailureDetails=null;
        otps.save(s);
        var result=fields("message","OTP sent successfully","phone",phone,"expiresIn",120,
            "isNewUser",users.findByPhone(phone).isEmpty(),"mock",mock);
        if (mock) result.put("otp",otp);
        return result;
    }
    @Transactional(noRollbackFor=ApiError.class)
    Map<String,Object> verifyOtp(AuthRequests.VerifyOtp dto) {
        String phone=dto.phone(); lock("otp:"+phone);
        if (dto.firebaseToken() != null && !dto.firebaseToken().isBlank()) external.firebase(dto.firebaseToken(),phone);
        else {
            OtpSession s=otps.findById(phone).orElse(null);
            if (s == null) {
                if (!(mock && "123456".equals(dto.otp()))) throw ApiError.unauthorized("OTP not found. Please request a new one.");
            } else if (s.expiresAt.isBefore(Instant.now())) {
                otps.delete(s);
                if (!(mock && "123456".equals(dto.otp()))) throw ApiError.unauthorized("OTP expired. Please request a new one.");
            } else if (s.attempts >= 5) {
                otps.delete(s);
                throw new ApiError(429,"Too Many Requests","Too many invalid attempts. Please request a new OTP.");
            } else if (!MessageDigest.isEqual(s.otpHash.getBytes(StandardCharsets.US_ASCII),hash(dto.otp()).getBytes(StandardCharsets.US_ASCII))) {
                s.attempts++; otps.save(s); throw ApiError.unauthorized("Invalid OTP");
            }
        }
        User u=users.findByPhone(phone).orElse(null);
        boolean isNew=u == null;
        if (isNew) {
            if (dto.name() == null || dto.name().isBlank()) throw ApiError.bad("Name is required for first-time registration");
            u=new User(); u.phone=phone; u.email=phone+"@phone.local"; u.name=dto.name().trim(); u.role="customer";
        } else if (dto.name() != null && !dto.name().isBlank() && (u.name == null || "User".equals(u.name))) u.name=dto.name().trim();
        u.isPhoneVerified=true; users.save(u); otps.deleteById(phone);
        var result=fields("message",isNew ? "Account created successfully" : "Login successful",
            "user",fields("id",u.id,"email",u.email,"name",u.name,"phone",u.phone,"role",u.role,
                "isPhoneVerified",u.isPhoneVerified,"storeName",u.storeName,"storeLogo",u.storeLogo,"permissions",u.permissions),
            "token",token(u,true,true),"isNewUser",isNew);
        return result;
    }
    @Transactional
    Map<String,Object> google(AuthRequests.GoogleLogin dto) {
        Map<?,?> info=external.google(dto.idToken());
        String email=info.get("email").toString().trim().toLowerCase(Locale.ROOT);
        lock("email:"+email);
        String encoded=json.writeValueAsString(List.of(email));
        boolean console=Boolean.TRUE.equals(dto.sellerConsole());
        User u=(console ? users.findConsoleGoogle(email,encoded) : users.findGoogle(email,encoded)).orElse(null);
        if (console && (u == null || "customer".equals(u.role)))
            throw ApiError.unauthorized("Google login is not enabled for this email. Please ask the Super Admin to add your Google login email.");
        if (!console && u != null && !"customer".equals(u.role))
            throw ApiError.unauthorized("This Google account is linked to a seller or admin account. Use a different Google account or sign in with your customer phone number.");
        if (u != null && !u.isActive) throw ApiError.unauthorized(console ?
            "Your vendor account is disabled. Please contact the Super Admin." : "This account is disabled.");
        if (u == null) {
            u=new User(); u.email=email; u.name=Objects.toString(info.get("name"),"Google User"); u.role="customer";
        }
        u.googleId=info.get("sub").toString();
        if (info.get("picture") != null) u.picture=info.get("picture").toString();
        u.isGoogleUser=true; users.save(u);
        return fields("message","Google login successful","user",fields("id",u.id,"email",u.email,"name",u.name,
            "role",u.role,"permissions",u.permissions,"picture",u.picture,"storeName",u.storeName),"token",token(u,false,false));
    }
}
