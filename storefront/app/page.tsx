import { Listing, asArray } from '@/components/Listing'

type SP = Promise<{ page?: string; attr?: string | string[] }>

export default async function Home({ searchParams }: { searchParams: SP }) {
  const sp = await searchParams
  return <Listing basePath="/" attrs={asArray(sp.attr)} page={Number(sp.page) || 1} />
}
