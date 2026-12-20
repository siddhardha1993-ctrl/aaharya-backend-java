package com.aaharya.catalogservice;

import com.aaharya.security.ServiceToken;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/internal/catalog")
class InternalCatalogController {
    private final CatalogService catalog;
    private final InventoryService inventory;
    private final String token;
    InternalCatalogController(CatalogService catalog,InventoryService inventory,@Value("${app.service-token}") String token) {
        this.catalog=catalog; this.inventory=inventory; this.token=token;
    }
    private void require(String supplied) { ServiceToken.require(token,supplied); }
    @GetMapping("/analytics")
    Map<String,Object> analytics(@RequestHeader(value="X-Service-Token",required=false) String supplied,
        @RequestParam(required=false) String sellerId) {
        require(supplied);
        if (sellerId!=null && !sellerId.matches("[a-fA-F0-9]{24}")) throw com.aaharya.security.ApiError.bad("Invalid seller ID");
        return catalog.analytics(sellerId);
    }
    @GetMapping("/products/{id}")
    Map<String,Object> product(@RequestHeader(value="X-Service-Token",required=false) String supplied,@PathVariable String id) {
        require(supplied); return catalog.product(id,false,null);
    }
    @PostMapping("/reservations/{id}")
    Map<String,Object> reserve(@RequestHeader(value="X-Service-Token",required=false) String supplied,@PathVariable String id,
                                @RequestBody List<Map<String,Object>> items) {
        require(supplied); return inventory.reserve(id,items);
    }
    @PostMapping("/reservations/{id}/{state}")
    Map<String,Object> transition(@RequestHeader(value="X-Service-Token",required=false) String supplied,@PathVariable String id,
                                   @PathVariable String state) {
        require(supplied); return inventory.transition(id,state);
    }
    @PostMapping("/returns/{id}/stock")
    Map<String,Object> restoreReturnedStock(@RequestHeader(value="X-Service-Token",required=false) String supplied,@PathVariable String id,
                                              @RequestBody List<Map<String,Object>> items) {
        require(supplied); return inventory.restoreReturn(id,items);
    }
}
