// com.sns.backend.service.MailService
package com.sns.backend.service;

import lombok.RequiredArgsConstructor;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class MailService {
    private final JavaMailSender mailSender;

    public void sendVerificationCode(String to, String code) {
        SimpleMailMessage msg = new SimpleMailMessage();
        msg.setTo(to);
        msg.setSubject("[SNS] 이메일 인증코드");
        msg.setText("인증코드: " + code + "\n유효시간: 10분");
        mailSender.send(msg);
    }
}
