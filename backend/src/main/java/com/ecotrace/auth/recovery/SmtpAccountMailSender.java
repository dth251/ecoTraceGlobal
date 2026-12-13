package com.ecotrace.auth.recovery;

import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class SmtpAccountMailSender implements AccountMailSender {
    private final JavaMailSender sender;
    private final AccountMailProperties props;
    public SmtpAccountMailSender(JavaMailSender sender,AccountMailProperties props){this.sender=sender;this.props=props;}
    @Override public void sendReset(String email,String rawToken){send(email,rawToken,"reset-password","Đặt lại mật khẩu / Reset password","Liên kết đặt lại mật khẩu / Password reset link");}
    @Override public void sendVerification(String email,String rawToken){send(email,rawToken,"verify-email","Xác thực email / Verify email","Liên kết xác thực email / Email verification link");}
    private void send(String email,String rawToken,String path,String subject,String message){
        if(!props.enabled())throw new IllegalStateException("Account mail disabled");
        SimpleMailMessage mail=new SimpleMailMessage();mail.setFrom(props.from());mail.setTo(email);mail.setSubject(subject);
        mail.setText(message+"\n\n"+props.publicBaseUrl()+"/"+path+"#token="+rawToken+"\n\nNếu không yêu cầu, bạn có thể bỏ qua email này. / If you did not request this, ignore this email.");
        sender.send(mail);
    }
}
