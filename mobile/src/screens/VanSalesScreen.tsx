import { Picker } from '@react-native-picker/picker'
import { useEffect, useState } from 'react'
import {
  ActivityIndicator,
  Alert,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  TouchableOpacity,
  View,
} from 'react-native'
import { apiClient } from '../api/client'
import type { Customer, Product, Vehicle, VanSaleLine } from '../api/types'
import { useAuth } from '../auth/AuthContext'

const emptyLine: VanSaleLine = { productId: 0, quantity: 1, unitPrice: 0, vatRate: 20 }

/**
 * bkz. serp-spec.md SS1.11 (Sicak Satis Sayfasi) ve SS2B ("Mobil-oncelikli
 * tasarlanir"), SS15 ek gorev 17. Tek kolonlu, kart benzeri form; ayni
 * backend uc noktasini (POST /api/sales/van-sales) web ile paylasir.
 */
export function VanSalesScreen() {
  const { logout, username } = useAuth()
  const [vehicles, setVehicles] = useState<Vehicle[]>([])
  const [customers, setCustomers] = useState<Customer[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [vehicleId, setVehicleId] = useState<number>(0)
  const [customerId, setCustomerId] = useState<number>(0)
  const [lines, setLines] = useState<VanSaleLine[]>([{ ...emptyLine }])
  const [loading, setLoading] = useState(true)
  const [submitting, setSubmitting] = useState(false)

  useEffect(() => {
    Promise.all([
      apiClient.get<Vehicle[]>('/api/sales/vehicles'),
      apiClient.get<Customer[]>('/api/sales/customers'),
      apiClient.get<Product[]>('/api/inventory/products'),
    ])
      .then(([v, c, p]) => {
        setVehicles(v.data)
        setCustomers(c.data)
        setProducts(p.data)
        if (v.data[0]) setVehicleId(v.data[0].id)
        if (c.data[0]) setCustomerId(c.data[0].id)
      })
      .finally(() => setLoading(false))
  }, [])

  const updateLine = (index: number, patch: Partial<VanSaleLine>) => {
    setLines((prev) => prev.map((l, i) => (i === index ? { ...l, ...patch } : l)))
  }

  const addLine = () => setLines((prev) => [...prev, { ...emptyLine }])
  const removeLine = (index: number) => setLines((prev) => prev.filter((_, i) => i !== index))

  const total = lines.reduce((sum, l) => sum + l.quantity * l.unitPrice * (1 + l.vatRate / 100), 0)

  const onSubmit = async () => {
    if (!vehicleId || !customerId || lines.some((l) => !l.productId)) {
      Alert.alert('Eksik bilgi', 'Arac, musteri ve tum kalemlerde urun secimi zorunlu')
      return
    }
    setSubmitting(true)
    try {
      await apiClient.post('/api/sales/van-sales', {
        vehicleId,
        customerId,
        lines: lines.filter((l) => l.productId),
      })
      Alert.alert('Basarili', 'Sicak satis kaydedildi')
      setLines([{ ...emptyLine }])
    } catch (err: any) {
      Alert.alert('Hata', err.response?.data?.message ?? 'Satis kaydedilemedi')
    } finally {
      setSubmitting(false)
    }
  }

  if (loading) {
    return (
      <View style={styles.center}>
        <ActivityIndicator size="large" />
      </View>
    )
  }

  return (
    <ScrollView style={styles.container} contentContainerStyle={{ padding: 16 }}>
      <View style={styles.header}>
        <Text style={styles.headerText}>{username}</Text>
        <TouchableOpacity onPress={logout}>
          <Text style={styles.logout}>Cikis</Text>
        </TouchableOpacity>
      </View>
      <Text style={styles.title}>Sicak Satis</Text>

      <Text style={styles.label}>Arac</Text>
      <View style={styles.pickerWrap}>
        <Picker selectedValue={vehicleId} onValueChange={(v) => setVehicleId(Number(v))}>
          {vehicles.map((v) => (
            <Picker.Item key={v.id} label={v.plateNumber} value={v.id} />
          ))}
        </Picker>
      </View>

      <Text style={styles.label}>Musteri</Text>
      <View style={styles.pickerWrap}>
        <Picker selectedValue={customerId} onValueChange={(v) => setCustomerId(Number(v))}>
          {customers.map((c) => (
            <Picker.Item key={c.id} label={c.companyName} value={c.id} />
          ))}
        </Picker>
      </View>

      <Text style={styles.sectionTitle}>Kalemler</Text>
      {lines.map((line, index) => (
        <View key={index} style={styles.lineCard}>
          <View style={styles.pickerWrap}>
            <Picker
              selectedValue={line.productId}
              onValueChange={(v) => {
                const product = products.find((p) => p.id === Number(v))
                updateLine(index, { productId: Number(v), unitPrice: product?.salesPrice ?? 0 })
              }}
            >
              <Picker.Item label="Urun seciniz" value={0} />
              {products.map((p) => (
                <Picker.Item key={p.id} label={p.productName} value={p.id} />
              ))}
            </Picker>
          </View>
          <View style={styles.lineRow}>
            <TextInput
              style={styles.smallInput}
              keyboardType="numeric"
              placeholder="Miktar"
              value={String(line.quantity)}
              onChangeText={(t) => updateLine(index, { quantity: Number(t) || 0 })}
            />
            <TextInput
              style={styles.smallInput}
              keyboardType="numeric"
              placeholder="Fiyat"
              value={String(line.unitPrice)}
              onChangeText={(t) => updateLine(index, { unitPrice: Number(t) || 0 })}
            />
            <TouchableOpacity onPress={() => removeLine(index)}>
              <Text style={styles.remove}>Sil</Text>
            </TouchableOpacity>
          </View>
        </View>
      ))}
      <TouchableOpacity style={styles.addLineButton} onPress={addLine}>
        <Text style={styles.addLineText}>+ Kalem Ekle</Text>
      </TouchableOpacity>

      <Text style={styles.total}>Toplam (KDV dahil): {total.toFixed(2)}</Text>

      <TouchableOpacity style={styles.submitButton} onPress={onSubmit} disabled={submitting}>
        {submitting ? <ActivityIndicator color="#fff" /> : <Text style={styles.submitText}>Satisi Kaydet</Text>}
      </TouchableOpacity>
    </ScrollView>
  )
}

const styles = StyleSheet.create({
  container: { flex: 1, backgroundColor: '#f4f5f7' },
  center: { flex: 1, justifyContent: 'center', alignItems: 'center' },
  header: { flexDirection: 'row', justifyContent: 'space-between', marginBottom: 8 },
  headerText: { color: '#333' },
  logout: { color: '#b00020' },
  title: { fontSize: 24, fontWeight: 'bold', marginBottom: 16 },
  label: { fontWeight: '600', marginTop: 8, marginBottom: 4 },
  sectionTitle: { fontSize: 18, fontWeight: 'bold', marginTop: 16, marginBottom: 8 },
  pickerWrap: { backgroundColor: 'white', borderRadius: 6, borderWidth: 1, borderColor: '#ccc' },
  lineCard: { backgroundColor: 'white', borderRadius: 8, padding: 8, marginBottom: 8 },
  lineRow: { flexDirection: 'row', gap: 8, marginTop: 8, alignItems: 'center' },
  smallInput: { flex: 1, borderWidth: 1, borderColor: '#ccc', borderRadius: 6, padding: 8 },
  remove: { color: '#b00020', paddingHorizontal: 8 },
  addLineButton: { padding: 10, alignItems: 'center' },
  addLineText: { color: '#2c5f2d', fontWeight: '600' },
  total: { fontSize: 16, fontWeight: 'bold', marginVertical: 12, textAlign: 'right' },
  submitButton: { backgroundColor: '#2c5f2d', borderRadius: 8, padding: 16, alignItems: 'center', marginBottom: 32 },
  submitText: { color: 'white', fontWeight: 'bold', fontSize: 16 },
})
