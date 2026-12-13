package com.clinai.site;
import jakarta.persistence.*;import org.hibernate.annotations.JdbcTypeCode;import org.hibernate.type.SqlTypes;import java.time.Instant;import java.util.UUID;
@Entity @Table(name="trial_sites") public class TrialSite {
@Id @GeneratedValue private UUID id;@Column(name="study_id",nullable=false)private UUID studyId;
@Column(name="site_code",nullable=false)private String siteCode;@Column(nullable=false)private String name;
@JdbcTypeCode(SqlTypes.CHAR) @Column(name="country_code",length=2)private String countryCode;private String timezone;
@Column(name="created_at",nullable=false,updatable=false)private Instant createdAt;
protected TrialSite(){} public TrialSite(UUID s,String c,String n,String country,String tz){studyId=s;siteCode=c;name=n;countryCode=country;timezone=tz;}
@PrePersist void create(){createdAt=Instant.now();}public UUID getId(){return id;}public UUID getStudyId(){return studyId;}
public String getSiteCode(){return siteCode;}public String getName(){return name;}public String getCountryCode(){return countryCode;}public String getTimezone(){return timezone;}
}