package com.serp.domain.notification;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 125 bölüm 3 - sistemden giden her mailin denetim kaydı (Tab 3). */
@Entity
@Table(name = "email_logs")
@Getter
@Setter
@NoArgsConstructor
public class EmailLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "to_email", nullable = false, length = 320)
    private String toEmail;

    @Column(name = "template_key", length = 50)
    private String templateKey;

    @Column(length = 500)
    private String subject;

    @Column(name = "document_number", length = 50)
    private String documentNumber;

    /** SUCCESS | FAILED */
    @Column(nullable = false, length = 20)
    private String status;

    @Column(name = "error_message", columnDefinition = "text")
    private String errorMessage;

    @Column(name = "sent_at", nullable = false)
    private LocalDateTime sentAt = LocalDateTime.now();
}
