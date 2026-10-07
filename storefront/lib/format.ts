/** Tutar gösterimi: TRY her yerde ₺ (ürün, sepet, ödeme, sipariş aynı biçimi kullanır). Sunucu ve istemci bileşenlerinden kullanılabilir. */
export function formatMoney(n: number, currency?: string | null): string {
  return `${n.toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })} ${currency === 'TRY' || !currency ? '₺' : currency}`
}
