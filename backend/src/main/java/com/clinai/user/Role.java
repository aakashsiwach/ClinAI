package com.clinai.user;
import jakarta.persistence.*; import java.util.UUID;
@Entity @Table(name="roles") public class Role {
@Id @GeneratedValue private UUID id; @Column(nullable=false,unique=true) private String name; private String description;
protected Role(){} public UUID getId(){return id;} public String getName(){return name;}
}