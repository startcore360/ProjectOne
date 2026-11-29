package com.edu360.api.certificate;

import com.edu360.api.config.TenantPrincipal;
import java.util.Map;
import java.util.UUID;

public interface YearEndCertificatePort {
    Map<String,Object> requestTransferCertificate(TenantPrincipal actor,UUID studentProfileId,String details,String noDuesOverrideReason);
    Map<String,Object> completeYearEndWithdrawal(TenantPrincipal actor,UUID certificateRequestId,String reason,String noDuesOverrideReason);
}
