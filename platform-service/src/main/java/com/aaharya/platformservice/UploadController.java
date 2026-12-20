package com.aaharya.platformservice;
import com.aaharya.security.ApiError;
import com.aaharya.storage.R2Storage;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
@RestController @RequestMapping("/upload")
class UploadController {
    private final R2Storage storage;
    private final JdbcTemplate db;
    private final WebpImageOptimizer optimizer;
    UploadController(R2Storage storage,JdbcTemplate db,WebpImageOptimizer optimizer) { this.storage=storage; this.db=db; this.optimizer=optimizer; }
    @PostMapping("/{kind}") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> upload(@PathVariable String kind,@RequestParam(value="file",required=false) MultipartFile file,@AuthenticationPrincipal Jwt jwt) throws java.io.IOException {
        String role=Objects.toString(jwt.getClaimAsString("role"),"");
        String folder=switch(kind) {
            case "product-image" -> "products"; case "category-image" -> "categories"; case "brand-logo" -> "brands";
            case "review-image" -> "reviews"; default -> throw new ApiError(404,"Not Found","Upload type not found");
        };
        if (!folder.equals("reviews") && !(Set.of("admin","superadmin").contains(role) || folder.equals("products") && role.equals("seller")))
            throw ApiError.forbidden("Access denied");
        if (file==null || file.isEmpty()) throw ApiError.bad("No file provided");
        String type=Objects.toString(file.getContentType(),"");
        if (!Set.of("image/jpeg","image/png","image/webp").contains(type)) throw ApiError.bad("Only JPG, PNG, and WebP images are allowed");
        if (file.getSize()>5*1024*1024) throw ApiError.bad("File size must be less than 5MB");
        byte[] b=file.getBytes();
        if (b.length<12) throw ApiError.bad("Invalid image file payload");
        boolean jpeg=b.length>=3 && b[0]==(byte)0xff && b[1]==(byte)0xd8 && b[2]==(byte)0xff;
        boolean png=b.length>=8 && Arrays.equals(Arrays.copyOf(b,8),new byte[]{(byte)137,80,78,71,13,10,26,10});
        boolean webp=b.length>=12 && new String(b,0,4).equals("RIFF") && new String(b,8,4).equals("WEBP");
        if (!((type.equals("image/jpeg") && jpeg) || (type.equals("image/png") && png) || (type.equals("image/webp") && webp)))
            throw ApiError.bad("File signature mismatch: file content does not match allowed image formats (JPEG, PNG, WebP)");
        byte[] optimized;
        try { optimized=optimizer.optimize(b); }
        catch (Exception ex) { optimized=b; }
        String url;
        try { url=storage.put(folder,"webp","image/webp",optimized); }
        catch (RuntimeException e) { throw new ApiError(503,"Service Unavailable","Image storage unavailable"); }
        db.update("insert into media_audit(actor_id,url) values (?,?)",jwt.getSubject(),url);
        return Map.of("url",url);
    }
}
