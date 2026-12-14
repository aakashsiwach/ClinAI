package com.clinai.security;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Service;
@Service
public class MailDeliveryService {
 private final JavaMailSender sender;private final String from;
 public MailDeliveryService(ObjectProvider<JavaMailSender> provider,@Value("${app.mail.from:no-reply@clinai.local}") String from){this.sender=provider.getIfAvailable();this.from=from;}
 public boolean available(){return sender instanceof JavaMailSenderImpl impl && impl.getHost()!=null && !impl.getHost().isBlank();}
 public void send(String to,String subject,String body){if(!available())throw new IllegalStateException("SMTP is not configured");SimpleMailMessage m=new SimpleMailMessage();m.setFrom(from);m.setTo(to);m.setSubject(subject);m.setText(body);sender.send(m);}
}