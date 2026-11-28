import { useRef, useState, type ChangeEvent, type DragEvent, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import MainLayout from '../components/layout/MainLayout'
import Icon from '../components/ui/Icon'
import { Banner } from '../components/ui/Feedback'
import { importacaoService, type ResultadoImportacaoLinkedIn } from '../api/services/importacaoService'
import styles from './ImportarLinkedInPage.module.css'
import ui from '../components/ui/ui.module.css'

const LIMITE = 10 * 1024 * 1024
const tamanho = (bytes: number) => bytes >= 1048576 ? `${(bytes / 1048576).toFixed(1)} MB` : `${Math.max(1, Math.round(bytes / 1024))} KB`

export default function ImportarLinkedInPage() {
  const entrada = useRef<HTMLInputElement>(null)
  const [arquivo, setArquivo] = useState<File | null>(null)
  const [arrastando, setArrastando] = useState(false)
  const [enviando, setEnviando] = useState(false)
  const [erro, setErro] = useState('')
  const [resultado, setResultado] = useState<ResultadoImportacaoLinkedIn | null>(null)

  function selecionar(file?: File) {
    setErro('')
    setResultado(null)
    if (!file) return
    const extensao = file.name.toLowerCase()
    if (!extensao.endsWith('.zip') && !extensao.endsWith('.csv')) {
      setArquivo(null); setErro('Selecione o arquivo .zip baixado do LinkedIn ou o CSV Job Applications.csv.'); return
    }
    if (file.size > LIMITE) {
      setArquivo(null); setErro('O arquivo deve ter no máximo 10 MB.'); return
    }
    setArquivo(file)
  }

  function aoSelecionar(e: ChangeEvent<HTMLInputElement>) { selecionar(e.target.files?.[0]) }
  function aoSoltar(e: DragEvent<HTMLDivElement>) {
    e.preventDefault(); setArrastando(false); selecionar(e.dataTransfer.files?.[0])
  }

  async function importar(e: FormEvent) {
    e.preventDefault()
    if (!arquivo) return
    setEnviando(true); setErro(''); setResultado(null)
    try {
      setResultado(await importacaoService.linkedin(arquivo))
      setArquivo(null)
      if (entrada.current) entrada.current.value = ''
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não foi possível importar o arquivo.')
    } finally {
      setEnviando(false)
    }
  }

  return (
    <MainLayout title="Importar do LinkedIn" backTo="/candidaturas">
      <div className={styles.wrap}>
        <p className={ui.intro}>Traga para o GenCand o histórico de vagas às quais você se candidatou pelo LinkedIn.</p>

        <section className={ui.card}>
          <h2 className={ui.cardTitle}>1. Exporte suas candidaturas no LinkedIn</h2>
          <ol className={styles.steps}>
            <li>Abra o LinkedIn no computador e acesse <b>Configurações e privacidade</b>.</li>
            <li>Entre em <b>Privacidade dos dados</b> e selecione <b>Obter uma cópia dos seus dados</b>.</li>
            <li>Solicite o arquivo de dados que contém <b>Job Applications</b> (Candidaturas a vagas) e aguarde o e-mail do LinkedIn.</li>
            <li>Baixe o arquivo ZIP disponibilizado pelo LinkedIn. Não é necessário descompactá-lo.</li>
          </ol>
          <p className={ui.hint}>O LinkedIn pode levar alguns minutos para preparar uma categoria específica ou até 24 horas para um arquivo maior. O link de download fica disponível por tempo limitado.</p>
          <a className={ui.secondary} href="https://www.linkedin.com/help/linkedin/answer/a1339364" target="_blank" rel="noreferrer">
            <Icon name="externo" size={16} />Ver instruções oficiais do LinkedIn
          </a>
        </section>

        <section className={ui.card}>
          <h2 className={ui.cardTitle}>2. Envie o arquivo</h2>
          <p className={ui.cardSub}>Aceitamos o ZIP original ou somente o CSV Job Applications.csv. Tamanho máximo: 10 MB.</p>
          <form onSubmit={e => void importar(e)} className={styles.form}>
            <div className={`${styles.drop} ${arrastando ? styles.dropOn : ''}`}
              onDragOver={e => { e.preventDefault(); setArrastando(true) }}
              onDragLeave={() => setArrastando(false)}
              onDrop={aoSoltar}>
              <Icon name="enviar" size={26} />
              {arquivo ? <><b>{arquivo.name}</b><span>{tamanho(arquivo.size)} · pronto para importar</span></>
                : <><b>Arraste o arquivo até aqui</b><span>ou escolha um arquivo do seu computador</span></>}
              <input ref={entrada} className="sr-only" type="file" accept=".zip,.csv,application/zip,text/csv" onChange={aoSelecionar} aria-label="Selecionar arquivo exportado do LinkedIn" />
              <button type="button" className={ui.secondary} onClick={() => entrada.current?.click()}>Escolher arquivo</button>
            </div>
            {arquivo && <div className={styles.actions}>
              <button type="button" className={ui.secondary} onClick={() => { setArquivo(null); if (entrada.current) entrada.current.value = '' }}>Remover arquivo</button>
              <button type="submit" className={ui.primary} disabled={enviando}>{enviando ? <><span className={ui.spinner} aria-hidden="true" />Importando…</> : 'Importar candidaturas'}</button>
            </div>}
          </form>
          {erro && <div className={styles.feedback}><Banner tom="Error" role="alert">{erro}</Banner></div>}
          {resultado && (
            <div className={styles.result} role="status">
              <h3>Importação concluída</h3>
              <div className={styles.numbers}>
                <div><strong>{resultado.importadas}</strong><span>Importadas</span></div>
                <div><strong>{resultado.duplicadas}</strong><span>Duplicadas ignoradas</span></div>
                <div><strong>{resultado.ignoradas}</strong><span>Linhas ignoradas</span></div>
              </div>
              {resultado.importadas > 0 && <p>As novas candidaturas foram registradas com status <b>Candidatada</b> e plataforma <b>LinkedIn</b>.</p>}
              {resultado.avisos.length > 0 && <ul>{resultado.avisos.map((aviso, i) => <li key={i}>{aviso}</li>)}</ul>}
              <Link to="/candidaturas" className={ui.primary}>Ver candidaturas</Link>
            </div>
          )}
        </section>

        <p className={styles.privacy}><Icon name="cadeado" size={16} />O arquivo é processado pela API do GenCand, vinculado somente à sua conta e não é armazenado após a importação.</p>
      </div>
    </MainLayout>
  )
}
