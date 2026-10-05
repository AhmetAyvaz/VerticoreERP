import { Listing, asArray } from '@/components/Listing'

export default async function SearchPage({ searchParams }: { searchParams: Promise<{ q?: string; page?: string; attr?: string | string[] }> }) {
  const sp = await searchParams
  const q = (sp.q ?? '').slice(0, 100)
  return (
    <>
      <h1>“{q}” için sonuçlar</h1>
      <Listing basePath="/ara" q={q} attrs={asArray(sp.attr)} page={Number(sp.page) || 1} />
    </>
  )
}
