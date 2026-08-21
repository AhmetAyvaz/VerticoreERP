package com.serp.service;

/**
 * bkz. GÖREV bölüm 2.A (RBAC Guard) - role_module_permissions matrisinden
 * BAĞIMSIZ, sabit-kodlu bir yetki tabanı gerektiren ekranlar (Müşteri/
 * Tedarikçi Grup Yönetimi) için. Genel modül-bazlı RBAC (bkz.
 * {@link com.serp.web.RbacGuardInterceptor}) yapılandırılabilir bir
 * matristir - bu istisna, o matristen bağımsız olarak "varsayılan olarak
 * sadece ADMIN ve MANAGER" kuralını sabit bir taban (floor) olarak zorlar.
 */
public class ForbiddenOperationException extends RuntimeException {

    public ForbiddenOperationException(String message) {
        super(message);
    }
}
