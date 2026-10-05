import { Listing, asArray } from '@/components/Listing'

export default async function CategoryPage({ params, searchParams }: { params: Promise<{ slug: string }>; searchParams: Promise<{ page?: string; attr?: string | string[] }> }) {
  const { slug } = await params
  const sp = await searchParams
  return (
    <>
      <h1>{decodeURIComponent(slug).replace(/-/g, ' ')}</h1>
      <Listing basePath={`/kategori/${slug}`} category={slug} attrs={asArray(sp.attr)} page={Number(sp.page) || 1} />
    </>
  )
}
