package com.clinai.user;
import jakarta.persistence.*; import java.time.Instant; import java.util.*;
@Entity @Table(name="app_users") public class AppUser {
@Id @GeneratedValue private UUID id;
@Column(nullable=false,unique=true) private String email;
@Column(name="display_name",nullable=false) private String displayName;
@Column(name="password_hash",nullable=false) private String passwordHash;
@Column(name="is_active",nullable=false) private boolean active=true;
@Column(name="created_at",nullable=false,updatable=false) private Instant createdAt;
@Column(name="updated_at",nullable=false) private Instant updatedAt;
@ManyToMany(fetch=FetchType.EAGER) @JoinTable(name="user_roles",joinColumns=@JoinColumn(name="user_id"),inverseJoinColumns=@JoinColumn(name="role_id")) private Set<Role> roles=new HashSet<>();
protected AppUser(){} public AppUser(String e,String n,String p,Role r){email=e;displayName=n;passwordHash=p;roles.add(r);}
@PrePersist void create(){Instant n=Instant.now();createdAt=n;updatedAt=n;} @PreUpdate void update(){updatedAt=Instant.now();}
public UUID getId(){return id;} public String getEmail(){return email;} public String getDisplayName(){return displayName;}
public String getPasswordHash(){return passwordHash;} public boolean isActive(){return active;} public Set<Role> getRoles(){return roles;}
}