import { apiUpload } from '../apiClient'

export interface ResultadoImportacaoLinkedIn {
  importadas: number
  duplicadas: number
  ignoradas: number
  avisos: string[]
}

export const importacaoService = {
  linkedin(arquivo: File): Promise<ResultadoImportacaoLinkedIn> {
    const dados = new FormData()
    dados.append('arquivo', arquivo)
    return apiUpload<ResultadoImportacaoLinkedIn>('/importacoes/linkedin', dados)
  },
}
