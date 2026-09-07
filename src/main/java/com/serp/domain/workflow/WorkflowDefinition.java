package com.serp.domain.workflow;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Arrays;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. test.md §15 (RC-4) - Workflow Engine FAZ 1. Bir belge tipinin durum grafiği tanımı
 * (durumlar + başlangıç + terminaller). Geçişlerin kendisi {@link WorkflowTransition}'da.
 */
@Entity
@Table(name = "workflow_definition")
@Getter
@Setter
@NoArgsConstructor
public class WorkflowDefinition {

    @Id
    @Column(name = "document_type", length = 40)
    private String documentType;

    @Column(nullable = false, length = 120)
    private String label;

    /** Tüm durumlar, virgülle ayrık (sıra = UI gösterim sırası). */
    @Column(nullable = false, columnDefinition = "text")
    private String states;

    @Column(name = "initial_state", nullable = false, length = 40)
    private String initialState;

    @Column(name = "terminal_states", nullable = false, columnDefinition = "text")
    private String terminalStates = "";

    @Column(length = 300)
    private String note;

    public List<String> stateList() {
        return split(states);
    }

    public List<String> terminalStateList() {
        return split(terminalStates);
    }

    private static List<String> split(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of();
        }
        return Arrays.stream(csv.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }
}
