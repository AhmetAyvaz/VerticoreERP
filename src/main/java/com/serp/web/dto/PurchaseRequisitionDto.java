package com.serp.web.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * bkz. PROGRESS madde 157 - Satınalma Talebi (İç Talep). MALİ VERİ TAŞIMAZ: fiyat, tutar,
 * KDV, iskonto, para birimi, tedarikçi/cari, ödeme tipi, sorumlu ALANLARI YOK.
 */
public class PurchaseRequisitionDto {

    private Long id;
    private String requisitionNo;
    private LocalDate requestDate;
    private Long requesterUserId;
    private String requesterUserName;
    private String requesterDept;
    private Long warehouseId;
    private String warehouseName;
    private LocalDate neededByDate;
    private String priority;          // NORMAL | ACIL | KRITIK
    private String status;            // enum key
    private String notes;
    private String rejectReason;
    private Long convertedOrderId;
    private String convertedOrderNo;
    private LocalDateTime createdAt;
    private List<Line> items = new ArrayList<>();

    public static class Line {
        private Long id;
        private Long productId;
        private String productName;
        private String stockCode;
        private String description;
        private BigDecimal quantity;
        private String unit;
        private BigDecimal currentStock;      // salt-okunur (form gösterimi)
        private BigDecimal availableStock;    // salt-okunur
        private BigDecimal orderedQuantity;
        private BigDecimal remainingOrderQuantity;
        private boolean shortClosed;

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public Long getProductId() { return productId; }
        public void setProductId(Long productId) { this.productId = productId; }
        public String getProductName() { return productName; }
        public void setProductName(String productName) { this.productName = productName; }
        public String getStockCode() { return stockCode; }
        public void setStockCode(String stockCode) { this.stockCode = stockCode; }
        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }
        public BigDecimal getQuantity() { return quantity; }
        public void setQuantity(BigDecimal quantity) { this.quantity = quantity; }
        public String getUnit() { return unit; }
        public void setUnit(String unit) { this.unit = unit; }
        public BigDecimal getCurrentStock() { return currentStock; }
        public void setCurrentStock(BigDecimal currentStock) { this.currentStock = currentStock; }
        public BigDecimal getAvailableStock() { return availableStock; }
        public void setAvailableStock(BigDecimal availableStock) { this.availableStock = availableStock; }
        public BigDecimal getOrderedQuantity() { return orderedQuantity; }
        public void setOrderedQuantity(BigDecimal orderedQuantity) { this.orderedQuantity = orderedQuantity; }
        public BigDecimal getRemainingOrderQuantity() { return remainingOrderQuantity; }
        public void setRemainingOrderQuantity(BigDecimal v) { this.remainingOrderQuantity = v; }
        public boolean isShortClosed() { return shortClosed; }
        public void setShortClosed(boolean shortClosed) { this.shortClosed = shortClosed; }
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getRequisitionNo() { return requisitionNo; }
    public void setRequisitionNo(String requisitionNo) { this.requisitionNo = requisitionNo; }
    public LocalDate getRequestDate() { return requestDate; }
    public void setRequestDate(LocalDate requestDate) { this.requestDate = requestDate; }
    public Long getRequesterUserId() { return requesterUserId; }
    public void setRequesterUserId(Long requesterUserId) { this.requesterUserId = requesterUserId; }
    public String getRequesterUserName() { return requesterUserName; }
    public void setRequesterUserName(String requesterUserName) { this.requesterUserName = requesterUserName; }
    public String getRequesterDept() { return requesterDept; }
    public void setRequesterDept(String requesterDept) { this.requesterDept = requesterDept; }
    public Long getWarehouseId() { return warehouseId; }
    public void setWarehouseId(Long warehouseId) { this.warehouseId = warehouseId; }
    public String getWarehouseName() { return warehouseName; }
    public void setWarehouseName(String warehouseName) { this.warehouseName = warehouseName; }
    public LocalDate getNeededByDate() { return neededByDate; }
    public void setNeededByDate(LocalDate neededByDate) { this.neededByDate = neededByDate; }
    public String getPriority() { return priority; }
    public void setPriority(String priority) { this.priority = priority; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public String getRejectReason() { return rejectReason; }
    public void setRejectReason(String rejectReason) { this.rejectReason = rejectReason; }
    public Long getConvertedOrderId() { return convertedOrderId; }
    public void setConvertedOrderId(Long convertedOrderId) { this.convertedOrderId = convertedOrderId; }
    public String getConvertedOrderNo() { return convertedOrderNo; }
    public void setConvertedOrderNo(String convertedOrderNo) { this.convertedOrderNo = convertedOrderNo; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public List<Line> getItems() { return items; }
    public void setItems(List<Line> items) { this.items = items; }
}
