import { useQuery } from '@tanstack/react-query'

import { get } from '@/lib/api'
import type { Conference } from '@/types/api'

/** The backend answers "no content" when no press conference is due. */
export const usePress = (id: number) => useQuery({ queryKey: [`/careers/${id}/press`], queryFn: async () => (await get<Conference | undefined>(`/careers/${id}/press`)) ?? null })
