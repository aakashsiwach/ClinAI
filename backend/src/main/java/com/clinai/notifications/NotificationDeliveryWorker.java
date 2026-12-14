package com.clinai.notifications;
import com.clinai.security.MailDeliveryService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
@Component
public class NotificationDeliveryWorker {
 private final JdbcTemplate jdbc;private final MailDeliveryService mail;
 public NotificationDeliveryWorker(JdbcTemplate j,MailDeliveryService m){jdbc=j;mail=m;}
 @Scheduled(fixedDelayString="${app.notifications.poll-ms:5000}") @Transactional
 public void deliver(){jdbc.update("UPDATE study_notifications SET delivery_status='FAILED',last_error='Recovered stale delivery lease',next_attempt_at=now(),processing_started_at=NULL WHERE delivery_status='PROCESSING' AND processing_started_at<now()-interval '15 minutes'");List<Map<String,Object>> rows=jdbc.queryForList("""
  SELECT n.id,n.channel,n.message,u.email,n.notification_type
  FROM study_notifications n JOIN app_users u ON u.id=n.recipient_id
  WHERE n.delivery_status IN ('PENDING','FAILED') AND n.attempt_count<8
    AND (n.next_attempt_at IS NULL OR n.next_attempt_at<=now())
  ORDER BY n.created_at LIMIT 25 FOR UPDATE OF n SKIP LOCKED
 """);for(Map<String,Object> r:rows){UUID id=(UUID)r.get("id");jdbc.update("UPDATE study_notifications SET delivery_status='PROCESSING',attempt_count=attempt_count+1,processing_started_at=now() WHERE id=?",id);try{if("EMAIL".equals(r.get("channel")))mail.send((String)r.get("email"),"ClinAI: "+r.get("notification_type"),(String)r.get("message"));jdbc.update("UPDATE study_notifications SET delivery_status='DELIVERED',delivered_at=now(),last_error=NULL,processing_started_at=NULL WHERE id=?",id);}catch(Exception e){int attempts=((Number)jdbc.queryForObject("SELECT attempt_count FROM study_notifications WHERE id=?",Integer.class,id)).intValue();long delay=Math.min(3600,30L*(1L<<Math.min(attempts,7)));jdbc.update("UPDATE study_notifications SET delivery_status='FAILED',last_error=?,next_attempt_at=now()+(? * interval '1 second'),processing_started_at=NULL WHERE id=?",safe(e.getMessage()),delay,id);}}}
 private String safe(String s){return s==null?"Delivery failed":s.substring(0,Math.min(300,s.length()));}
}