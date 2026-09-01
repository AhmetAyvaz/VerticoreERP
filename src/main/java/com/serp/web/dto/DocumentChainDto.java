package com.serp.web.dto;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 118 - "Bağlı Belgeler Drawer" için TAM evrak zinciri
 * (Teklif → Sipariş → İrsaliye(ler) → Fatura → Yevmiye Fişi). Tıklanan belgeden BFS ile
 * ulaşılan tüm bağlı belgeler `nodes` içinde zincir aşamasına göre sıralı döner.
 */
@Getter
@Setter
@NoArgsConstructor
public class DocumentChainDto {

    private String currentType;
    private Long currentId;
    private List<Node> nodes = new ArrayList<>();

    @Getter
    @Setter
    @NoArgsConstructor
    public static class Node {
        private String type;
        private String typeLabel;
        private Long id;
        private String number;
        private String partyName;
        private String date;
        private String statusLabel;
        private Integer itemCount;
        private BigDecimal netTotal;
        private BigDecimal vatTotal;
        private BigDecimal grandTotal;
        private String listRoute;
        /** Zincir aşama sırası (0=Teklif, 1=Sipariş, 2=İrsaliye, 3=Fatura, 4=Yevmiye). */
        private int stage;
        private boolean current;
        private List<Item> items = new ArrayList<>();
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class Item {
        private String productName;
        private BigDecimal quantity;
        private String unit;
        private BigDecimal unitPrice;
        private BigDecimal vatRate;
        private BigDecimal lineTotal;
    }
}
