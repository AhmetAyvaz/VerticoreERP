package com.serp.service.einvoice;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** GetCustomerCreditInfo yanıtı: WSDL'deki alanlar (Product, Credits, LastBuyedQuantity, ContractEndDate, IsPrepaid, IsNeedToBuy). */
class UyumsoftCreditInfoParseTest {

    @Test
    void parsesElementBasedResponse() {
        String xml = """
                <s:Envelope><s:Body><GetCustomerCreditInfoResponse><GetCustomerCreditInfoResult IsSucceded="true">
                <Value>
                  <CustomerCreditInfo>
                    <VknTckn>3001395951</VknTckn><Product>e-Fatura</Product><TypeId>1</TypeId>
                    <ContractEndDate>2027-03-31T00:00:00</ContractEndDate><Credits>742</Credits>
                    <LastBuyedQuantity>1000</LastBuyedQuantity><IsNeedToBuy>false</IsNeedToBuy><IsPrepaid>true</IsPrepaid>
                  </CustomerCreditInfo>
                  <CustomerCreditInfo>
                    <Product>e-Arşiv</Product><Credits>58</Credits><IsNeedToBuy>true</IsNeedToBuy><IsPrepaid>true</IsPrepaid>
                  </CustomerCreditInfo>
                </Value></GetCustomerCreditInfoResult></GetCustomerCreditInfoResponse></s:Body></s:Envelope>
                """;
        var items = UyumsoftEInvoiceClient.parseCreditInfo(xml);
        assertThat(items).hasSize(2);
        assertThat(items.get(0).product()).isEqualTo("e-Fatura");
        assertThat(items.get(0).credits()).isEqualTo(742);
        assertThat(items.get(0).lastBoughtQuantity()).isEqualTo(1000);
        assertThat(items.get(0).contractEnd()).isEqualTo(LocalDate.of(2027, 3, 31));
        assertThat(items.get(0).prepaid()).isTrue();
        assertThat(items.get(0).needToBuy()).isFalse();
        assertThat(items.get(1).credits()).isEqualTo(58);
        assertThat(items.get(1).needToBuy()).isTrue();
    }

    @Test
    void parsesAttributeBasedResponse() {
        String xml = "<Value><CustomerCreditInfo Product=\"e-Fatura\" Credits=\"12\" IsPrepaid=\"false\" IsNeedToBuy=\"true\"/></Value>";
        var items = UyumsoftEInvoiceClient.parseCreditInfo(xml);
        assertThat(items).hasSize(1);
        assertThat(items.get(0).credits()).isEqualTo(12);
        assertThat(items.get(0).needToBuy()).isTrue();
    }

    @Test
    void emptyOrMissingBodyGivesNoItems() {
        assertThat(UyumsoftEInvoiceClient.parseCreditInfo(null)).isEmpty();
        assertThat(UyumsoftEInvoiceClient.parseCreditInfo("<Envelope/>")).isEmpty();
    }
}
