package com.edu360.api.imports;
import java.util.UUID;import org.springframework.http.CacheControl;import org.springframework.http.ContentDisposition;import org.springframework.http.HttpHeaders;import org.springframework.http.MediaType;import org.springframework.http.ResponseEntity;import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;import org.springframework.web.bind.annotation.PathVariable;import org.springframework.web.bind.annotation.RequestMapping;import org.springframework.web.bind.annotation.RestController;
import com.edu360.api.config.TenantPrincipal;import com.edu360.api.exception.UnauthorizedException;import com.edu360.api.rbac.RbacPrincipal;import lombok.RequiredArgsConstructor;
@RestController @RequestMapping({"/v1/tenants/{tenantId}","/api/tenants/{tenantId}"}) @RequiredArgsConstructor
public class SignInSheetController {
 private final SignInSheetService service;
 @GetMapping("/imports/{importJobId}/sign-in-sheet")
 public ResponseEntity<byte[]> download(@PathVariable UUID tenantId,@PathVariable UUID importJobId,Authentication auth){
  if(auth==null||!(auth.getPrincipal() instanceof TenantPrincipal p))throw new UnauthorizedException("Sign-in sheet downloads require an authenticated tenant user.");
  if(!tenantId.equals(p.tenantId()))throw new UnauthorizedException("The tenant in the request does not match your signed-in tenant.");
  byte[] pdf=service.download(new RbacPrincipal(p.tenantId(),p.userAccountId()),tenantId,importJobId);
  return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).cacheControl(CacheControl.noStore()).header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename("edu360-sign-in-sheet.pdf").build().toString()).body(pdf);
 }
}
