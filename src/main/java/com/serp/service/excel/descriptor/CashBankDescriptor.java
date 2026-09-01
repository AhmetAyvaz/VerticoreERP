package com.serp.service.excel.descriptor;

import com.serp.service.excel.ExcelColumn;
import com.serp.service.excel.ExcelEntityDescriptor;
import com.serp.web.CashBankAccountController;
import com.serp.web.dto.CashBankAccountDto;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** bkz. PROGRESS madde 120 bölüm 3 - Kasa/Banka Listesi Excel descriptor'ı. */
@Component
public class CashBankDescriptor extends AbstractExcelDescriptor implements ExcelEntityDescriptor {

    private final CashBankAccountController controller;

    public CashBankDescriptor(CashBankAccountController controller) {
        this.controller = controller;
    }

    @Override
    public String key() {
        return "CASH_BANK_ACCOUNTS";
    }

    @Override
    public String sheetName() {
        return "Kasa-Banka";
    }

    @Override
    public int dependencyStage() {
        return 30;
    }

    @Override
    public List<ExcelColumn> columns() {
        return List.of(
                ExcelColumn.req("Hesap Adı"),
                ExcelColumn.req("Hesap Tipi (KASA/BANKA/POS)"),
                ExcelColumn.opt("Hesap Kodu"),
                ExcelColumn.opt("Para Birimi"),
                ExcelColumn.opt("Banka Adı"),
                ExcelColumn.opt("IBAN"),
                ExcelColumn.opt("Şube No"),
                ExcelColumn.opt("Hesap No"),
                ExcelColumn.opt("Komisyon Oranı (%)"),
                ExcelColumn.opt("Komisyon KDV (%)"),
                ExcelColumn.opt("Valör Günü"));
    }

    @Override
    public List<Map<String, String>> exportRows(Long companyId) {
        List<Map<String, String>> out = new ArrayList<>();
        for (CashBankAccountDto d : controller.list()) {
            Map<String, String> r = new LinkedHashMap<>();
            r.put("Hesap Adı", str(d.getAccountName()));
            r.put("Hesap Tipi (KASA/BANKA/POS)", str(d.getAccountType()));
            r.put("Hesap Kodu", str(d.getAccountCode()));
            r.put("Para Birimi", str(d.getCurrency()));
            r.put("Banka Adı", str(d.getBankName()));
            r.put("IBAN", str(d.getIban()));
            r.put("Şube No", str(d.getBranchNo()));
            r.put("Hesap No", str(d.getAccountNo()));
            r.put("Komisyon Oranı (%)", str(d.getCommissionRate()));
            r.put("Komisyon KDV (%)", str(d.getCommissionVatRate()));
            r.put("Valör Günü", str(d.getValorDays()));
            out.add(r);
        }
        return out;
    }

    @Override
    public void importRow(Long companyId, Long userId, Map<String, String> row) {
        CashBankAccountDto dto = new CashBankAccountDto();
        dto.setAccountName(s(row, "Hesap Adı"));
        dto.setAccountType(s(row, "Hesap Tipi (KASA/BANKA/POS)"));
        dto.setAccountCode(s(row, "Hesap Kodu"));
        dto.setCurrency(s(row, "Para Birimi"));
        dto.setBankName(s(row, "Banka Adı"));
        dto.setIban(s(row, "IBAN"));
        dto.setBranchNo(s(row, "Şube No"));
        dto.setAccountNo(s(row, "Hesap No"));
        dto.setCommissionRate(dec(row, "Komisyon Oranı (%)"));
        dto.setCommissionVatRate(dec(row, "Komisyon KDV (%)"));
        dto.setValorDays(intg(row, "Valör Günü"));
        controller.create(dto);
    }
}
