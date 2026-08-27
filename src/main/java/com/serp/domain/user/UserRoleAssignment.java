package com.serp.domain.user;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. Role.java sınıf yorumu - kullanıcı &lt;-&gt; dinamik Role çoktan-çoğa (bkz. V67
 * migration, GÖREV bölüm 9.A "Rol(ler)" çoğul ifadesi). Eski, tekil {@code User.role}
 * (enum) alanıyla KARIŞTIRILMASIN - o hâlâ mevcut RBAC katmanının kaynağıdır. */
@Entity
@Table(name = "user_role_assignments")
@Getter
@Setter
@NoArgsConstructor
public class UserRoleAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "role_id", nullable = false)
    private Long roleId;
}
