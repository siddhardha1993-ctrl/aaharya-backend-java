package com.aaharya.catalogservice;

import java.util.Map;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
class CatalogController {
    private final CatalogService service;
    CatalogController(CatalogService service) { this.service=service; }
    @GetMapping("/products")
    List<Map<String,Object>> products(@RequestParam Map<String,String> filters,@AuthenticationPrincipal Jwt jwt) { return service.products(filters,jwt); }
    @GetMapping("/products/filters")
    Map<String,Object> filters() { return service.filters(); }
    @GetMapping("/products/slug/{slug}")
    Map<String,Object> slug(@PathVariable String slug,@AuthenticationPrincipal Jwt jwt) { return service.product(slug,true,jwt); }
    @GetMapping("/products/{id}")
    Map<String,Object> product(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return service.product(id,false,jwt); }
    @PostMapping("/products") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> create(@RequestBody Map<String,Object> body,@AuthenticationPrincipal Jwt jwt) { return service.saveProduct(null,body,jwt); }
    @PutMapping("/products/{id}")
    Map<String,Object> update(@PathVariable String id,@RequestBody Map<String,Object> body,@AuthenticationPrincipal Jwt jwt) { return service.saveProduct(id,body,jwt); }
    @DeleteMapping("/products/{id}")
    Map<String,Object> delete(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return service.deleteProduct(id,jwt); }
    @PostMapping("/products/{id}/submit-for-approval") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> submit(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return service.action(id,"submit",null,jwt); }
    @PatchMapping("/products/{id}/approve")
    Map<String,Object> approve(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return service.action(id,"approve",null,jwt); }
    @PatchMapping("/products/{id}/reject")
    Map<String,Object> reject(@PathVariable String id,@RequestBody Map<String,Object> body,@AuthenticationPrincipal Jwt jwt) { return service.action(id,"reject",body.get("reason"),jwt); }
    @PutMapping("/products/{id}/featured")
    Map<String,Object> featured(@PathVariable String id,@RequestBody Map<String,Object> body,@AuthenticationPrincipal Jwt jwt) { return service.action(id,"featured",body.get("isFeatured"),jwt); }
    @PutMapping("/products/{id}/new-arrival")
    Map<String,Object> arrival(@PathVariable String id,@RequestBody Map<String,Object> body,@AuthenticationPrincipal Jwt jwt) { return service.action(id,"new-arrival",body.get("isNewArrival"),jwt); }
    @PutMapping("/products/{id}/active")
    Map<String,Object> active(@PathVariable String id,@RequestBody Map<String,Object> body,@AuthenticationPrincipal Jwt jwt) { return service.action(id,"active",body.get("isActive"),jwt); }
    @GetMapping("/categories")
    List<Map<String,Object>> categories(@RequestParam(defaultValue="false") boolean includeInactive) { return service.taxonomy("category",includeInactive,null); }
    @GetMapping("/categories/sub/list")
    List<Map<String,Object>> subcategories(@RequestParam(required=false) String categoryId,@RequestParam(defaultValue="false") boolean includeInactive) { return service.taxonomy("subcategory",includeInactive,categoryId); }
    @GetMapping("/categories/sub/{id}")
    Map<String,Object> subcategory(@PathVariable String id) { return service.taxonomyOne("subcategory",id); }
    @PostMapping("/categories/sub") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> createSub(@RequestBody Map<String,Object> body,@AuthenticationPrincipal Jwt jwt) { return service.saveTaxonomy("subcategory",null,body,jwt); }
    @PutMapping("/categories/sub/{id}")
    Map<String,Object> updateSub(@PathVariable String id,@RequestBody Map<String,Object> body,@AuthenticationPrincipal Jwt jwt) { return service.saveTaxonomy("subcategory",id,body,jwt); }
    @DeleteMapping("/categories/sub/{id}")
    Map<String,Object> deleteSub(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return service.deleteTaxonomy("subcategory",id,jwt); }
    @GetMapping("/categories/{id}")
    Map<String,Object> category(@PathVariable String id) { return service.taxonomyOne("category",id); }
    @PostMapping("/categories") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> createCategory(@RequestBody Map<String,Object> body,@AuthenticationPrincipal Jwt jwt) { return service.saveTaxonomy("category",null,body,jwt); }
    @PutMapping("/categories/{id}")
    Map<String,Object> updateCategory(@PathVariable String id,@RequestBody Map<String,Object> body,@AuthenticationPrincipal Jwt jwt) { return service.saveTaxonomy("category",id,body,jwt); }
    @DeleteMapping("/categories/{id}")
    Map<String,Object> deleteCategory(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return service.deleteTaxonomy("category",id,jwt); }
    @GetMapping("/brands")
    List<Map<String,Object>> brands(@RequestParam(defaultValue="false") boolean includeInactive) { return service.taxonomy("brand",includeInactive,null); }
    @GetMapping("/brands/{id}")
    Map<String,Object> brand(@PathVariable String id) { return service.taxonomyOne("brand",id); }
    @PostMapping("/brands") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> createBrand(@RequestBody Map<String,Object> body,@AuthenticationPrincipal Jwt jwt) { return service.saveTaxonomy("brand",null,body,jwt); }
    @PutMapping("/brands/{id}")
    Map<String,Object> updateBrand(@PathVariable String id,@RequestBody Map<String,Object> body,@AuthenticationPrincipal Jwt jwt) { return service.saveTaxonomy("brand",id,body,jwt); }
    @DeleteMapping("/brands/{id}")
    Map<String,Object> deleteBrand(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return service.deleteTaxonomy("brand",id,jwt); }
}
