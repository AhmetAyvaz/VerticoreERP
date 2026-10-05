export const metadata = { title: 'Ödeme sonucu', robots: { index: false } }

export default async function PaymentResult({ searchParams }: { searchParams: Promise<{ no?: string; durum?: string; hata?: string }> }) {
  const { no, durum, hata } = await searchParams
  if (hata || !no) {
    return (<><h1>Ödeme tamamlanamadı</h1><p className="error" role="alert">{hata ?? 'Ödeme sonucu alınamadı.'}</p><p>Sepetiniz korunmuştur. <a href="/sepet">Sepete dön</a></p></>)
  }
  return (
    <>
      <h1>Siparişiniz alındı</h1>
      <p>Sipariş no: <strong>{no}</strong></p>
      {durum === 'PAYMENT_VERIFYING' && <p>Ödemeniz güvenlik doğrulamasındadır; sonuçlandığında siparişiniz işleme alınacaktır.</p>}
      {durum === 'ERROR' && <p>Ödemeniz alındı; siparişiniz işleme alınırken bir gecikme oldu, ekibimiz ilgileniyor.</p>}
    </>
  )
}
