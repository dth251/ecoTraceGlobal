package com.ecotrace.passport;

import com.ecotrace.passport.domain.Passport;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PassportLifecycleService {
    private final PassportRepository passports;
    public PassportLifecycleService(PassportRepository passports){this.passports=passports;}
    public record LifecycleView(String status,int versionNumber,String previousPublicCode,String replacementPublicCode,String latestPublicCode){}
    @Transactional(readOnly=true)
    public LifecycleView describe(Passport passport){
        var chain=passports.findAllByOrganizationIdAndPeriodIdAndProductIdOrderByVersionNumberAsc(passport.getOrganizationId(),passport.getPeriodId(),passport.getProductId());
        String previous=null,replacement=null,latest=passport.getPublicCode();
        for(var member:chain){
            if(member.getId()!=null&&member.getId().equals(passport.getPreviousPassportId()))previous=member.getPublicCode();
            if(passport.getId()!=null&&passport.getId().equals(member.getPreviousPassportId()))replacement=member.getPublicCode();
            latest=member.getPublicCode();
        }
        return new LifecycleView(passport.isRevoked()?"REVOKED":replacement!=null?"SUPERSEDED":"VALID",passport.getVersionNumber(),previous,replacement,latest);
    }
}
