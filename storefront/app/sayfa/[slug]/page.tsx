import type { Metadata } from 'next'
import { notFound } from 'next/navigation'
import { StoreApiError, storeFetch } from '@/lib/api'

type Doc = { title: string; body: string }

async function load(slug: string): Promise<Doc> {
  try {
    return await storeFetch<Doc>(`/pages/${encodeURIComponent(slug)}`)
  } catch (e) {
    if (e instanceof StoreApiError && e.status === 404) notFound()
    throw e
  }
}

export async function generateMetadata({ params }: { params: Promise<{ slug: string }> }): Promise<Metadata> {
  return { title: (await load((await params).slug)).title }
}

/** İçerik düz metindir; React metni kaçışlar (HTML yorumlanmaz). */
export default async function InfoPage({ params }: { params: Promise<{ slug: string }> }) {
  const d = await load((await params).slug)
  return <><h1>{d.title}</h1><pre className="text">{d.body}</pre></>
}
