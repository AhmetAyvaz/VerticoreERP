package com.serp.engine.dynamic.component;

import com.serp.domain.accounting.AmountBasis;
import com.serp.domain.accounting.PostingSide;
import com.serp.engine.PostingContext;
import com.serp.engine.ResolvedPostingLine;
import java.util.List;

/**
 * bkz. PROGRESS madde 241 - {@code VatRateAccountRouter}/{@code SpecialTaxAccountRouter}/{@code
 * ProductAccountRouter}'ın ORTAK imzası (`route(token, side, basis, context)`) - bu 3 router
 * arasında paylaşılan bir Java arayüzü OLMADIĞINDAN (bilinçli, madde 235'in "isim çakışması
 * yaratmama" kuralı - bkz. o sınıfların yorumu), {@link RoutedAccountComponent} metod referansı
 * (`vatRateAccountRouter::route` gibi) ile HERHANGİ birine bağlanabilsin diye tanımlanan
 * fonksiyonel arayüz. Router'ların KENDİSİ DEĞİŞMİYOR.
 */
@FunctionalInterface
public interface AccountLineRouter {
    List<ResolvedPostingLine> route(String rawAccountCodeOrToken, PostingSide side, AmountBasis basis, PostingContext context);
}
