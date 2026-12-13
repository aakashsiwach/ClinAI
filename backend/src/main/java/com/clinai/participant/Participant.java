package com.clinai.participant;
import jakarta.persistence.*; import org.hibernate.annotations.JdbcTypeCode; import org.hibernate.type.SqlTypes;import java.time.*;import java.util.UUID;
@Entity @Table(name="participants") public class Participant {
@Id @GeneratedValue private UUID id;@Column(name="study_id",nullable=false)private UUID studyId;@Column(name="site_id",nullable=false)private UUID siteId;
@Column(name="participant_code",nullable=false)private String participantCode;@Enumerated(EnumType.STRING)@JdbcTypeCode(SqlTypes.NAMED_ENUM)@Column(nullable=false)private ParticipantStatus status=ParticipantStatus.SCREENING;
@Column(name="consented_on")private LocalDate consentedOn;@Column(name="enrolled_on")private LocalDate enrolledOn;
@Column(name="created_at",nullable=false,updatable=false)private Instant createdAt;@Column(name="updated_at",nullable=false)private Instant updatedAt;
protected Participant(){}public Participant(UUID s,UUID site,String code,ParticipantStatus st,LocalDate consent,LocalDate enrolled){studyId=s;siteId=site;participantCode=code;status=st==null?ParticipantStatus.SCREENING:st;consentedOn=consent;enrolledOn=enrolled;}
@PrePersist void create(){Instant n=Instant.now();createdAt=n;updatedAt=n;}@PreUpdate void update(){updatedAt=Instant.now();}
public UUID getId(){return id;}public UUID getStudyId(){return studyId;}public UUID getSiteId(){return siteId;}public String getParticipantCode(){return participantCode;}public ParticipantStatus getStatus(){return status;}public LocalDate getConsentedOn(){return consentedOn;}public LocalDate getEnrolledOn(){return enrolledOn;}
}