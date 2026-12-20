package com.aaharya.assistanceservice;
import com.aaharya.security.ApiError;
import java.time.Duration;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;
@Component
class AiClient {
 private final String base,token;
 private final int timeout;
 private final RestClient http;
 AiClient(@Value("$"+"{app.chatbot-ai-service-url:}") String base,
          @Value("$"+"{app.chatbot-service-token:}") String token,
          @Value("$"+"{app.chatbot-ai-timeout-ms:30000}") int timeout) {
  this.base=base.replaceAll("/+$",""); this.token=token; this.timeout=Math.max(1000,Math.min(timeout,120000));
  var factory=new SimpleClientHttpRequestFactory();
  factory.setConnectTimeout(Duration.ofSeconds(5)); factory.setReadTimeout(Duration.ofMillis(this.timeout));
  this.http=RestClient.builder().requestFactory(factory).build();
 }
 @SuppressWarnings("unchecked")
 Map<String,Object> call(String path,Map<String,Object> payload) {
  if (base.isBlank() || token.isBlank()) throw new ApiError(503,"Service Unavailable","The shopping assistant is not configured.");
  try {
   Map<?,?> result=http.post().uri(base+"/api/chatbot"+path).header("X-Chatbot-Service-Token",token).body(payload)
      .retrieve().body(Map.class);
   if (result==null) throw new IllegalStateException();
   var clean=new LinkedHashMap<String,Object>(); result.forEach((k,v)->clean.put(k.toString(),v)); return clean;
  } catch (org.springframework.web.client.HttpStatusCodeException e) {
   if (e.getStatusCode().value()==503 || e.getStatusCode().value()==504)
    throw new ApiError(503,"Service Unavailable","The shopping assistant is temporarily unavailable.");
   throw new ApiError(502,"Bad Gateway","The shopping assistant could not process that request.");
  } catch (org.springframework.web.client.ResourceAccessException e) {
   throw new ApiError(503,"Service Unavailable","The shopping assistant is temporarily unavailable.");
  } catch (RuntimeException e) {
   if (e instanceof ApiError api) throw api;
   throw new ApiError(502,"Bad Gateway","The shopping assistant could not process that request.");
  }
 }
}
