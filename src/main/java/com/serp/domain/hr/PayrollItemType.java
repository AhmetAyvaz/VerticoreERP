package com.serp.domain.hr;

/** bkz. PayrollItemDefinition sınıf yorumu - EARNING (kazanç, brüte/net'e eklenir) | DEDUCTION
 * (kesinti, net'ten düşülür, SGK/GV matrahını hiç ETKİLEMEZ - avans/icra İLE AYNI mantık). */
public enum PayrollItemType {
    EARNING,
    DEDUCTION
}
