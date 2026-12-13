package com.ecotrace.auth.recovery;

public interface AccountMailSender {
    void sendReset(String email,String rawToken);
    void sendVerification(String email,String rawToken);
}
