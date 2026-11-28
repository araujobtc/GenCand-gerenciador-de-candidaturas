package com.gencand.gencand_api.service;

import com.gencand.gencand_api.dto.response.ImportacaoLinkedInResponse;
import com.gencand.gencand_api.entity.Candidatura;
import com.gencand.gencand_api.entity.HistoricoStatus;
import com.gencand.gencand_api.entity.Plataforma;
import com.gencand.gencand_api.entity.Usuario;
import com.gencand.gencand_api.repository.CandidaturaRepository;
import com.gencand.gencand_api.repository.HistoricoStatusRepository;
import com.gencand.gencand_api.repository.PlataformaRepository;
import com.gencand.gencand_api.util.ValidacaoUrl;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

@Service
@RequiredArgsConstructor
public class ImportacaoLinkedInService {

    private static final long LIMITE_UPLOAD = 10L * 1024 * 1024;
    private static final long LIMITE_DESCOMPACTADO = 20L * 1024 * 1024;
    private static final int LIMITE_LINHAS = 5000;
    private static final int LIMITE_AVISOS = 20;
    private static final String STATUS_IMPORTADO = "CANDIDATADA";

    private final CandidaturaRepository candidaturaRepository;
    private final PlataformaRepository plataformaRepository;
    private final HistoricoStatusRepository historicoStatusRepository;
    private final UsuarioService usuarioService;

    @Transactional
    public ImportacaoLinkedInResponse importar(MultipartFile arquivo, UUID usuarioId) {
        if (arquivo == null || arquivo.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Selecione o arquivo exportado pelo LinkedIn.");
        }
        if (arquivo.getSize() > LIMITE_UPLOAD) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "O arquivo deve ter no máximo 10 MB.");
        }

        try {
            List<ArquivoCsv> arquivos = extrairCsvs(arquivo);
            if (arquivos.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Não encontrei o arquivo Job Applications.csv no arquivo enviado.");
            }

            Usuario usuario = usuarioService.buscarPorId(usuarioId);
            List<Candidatura> existentes = candidaturaRepository.findByUsuarioId(usuarioId);
            Set<String> chavesExistentes = new HashSet<>();
            for (Candidatura candidatura : existentes) {
                chavesExistentes.add(chave(candidatura.getLink(), candidatura.getTitulo(),
                        candidatura.getEmpresa(), candidatura.getDataCandidatura()));
            }

            Plataforma plataforma = null;
            int importadas = 0;
            int duplicadas = 0;
            int ignoradas = 0;
            int linhasLidas = 0;
            List<String> avisos = new ArrayList<>();

            for (ArquivoCsv csv : arquivos) {
                List<List<String>> tabela = lerCsv(csv.conteudo());
                if (tabela.isEmpty()) continue;

                Map<String, Integer> colunas = mapearColunas(tabela.get(0));
                Integer idxTitulo = coluna(colunas, "jobtitle", "title", "job", "titulodavaga", "cargo");
                Integer idxEmpresa = coluna(colunas, "companyname", "company", "nomedaempresa", "empresa");
                Integer idxData = coluna(colunas, "applicationdate", "applieddate", "dateapplied",
                        "datadacandidatura", "datadecandidatura", "date");
                Integer idxLink = coluna(colunas, "jobpostingurl", "joburl", "jobpostinglink",
                        "url", "linkdavaga", "link");

                if (idxTitulo == null || idxEmpresa == null || idxData == null) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "O CSV não contém as colunas esperadas de título da vaga, empresa e data da candidatura.");
                }

                for (int i = 1; i < tabela.size(); i++) {
                    if (++linhasLidas > LIMITE_LINHAS) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                                "O arquivo ultrapassa o limite de 5.000 candidaturas por importação.");
                    }

                    List<String> linha = tabela.get(i);
                    String titulo = valor(linha, idxTitulo);
                    String empresa = valor(linha, idxEmpresa);
                    LocalDate data = parseData(valor(linha, idxData));
                    String linkOriginal = idxLink == null ? "" : valor(linha, idxLink);

                    if (titulo.isBlank() || empresa.isBlank() || data == null) {
                        ignoradas++;
                        adicionarAviso(avisos, "Uma linha foi ignorada por não conter título, empresa ou data válida.");
                        continue;
                    }

                    String link = validarLinkOpcional(linkOriginal);
                    String chave = chave(link, titulo, empresa, data);
                    if (!chavesExistentes.add(chave)) {
                        duplicadas++;
                        continue;
                    }

                    if (plataforma == null) {
                        plataforma = plataformaRepository.findByUsuarioIdAndNomeIgnoreCase(usuarioId, "LinkedIn")
                                .orElseGet(() -> {
                                    Plataforma nova = new Plataforma();
                                    nova.setUsuario(usuario);
                                    nova.setNome("LinkedIn");
                                    nova.setDominio("linkedin.com");
                                    return plataformaRepository.save(nova);
                                });
                    }

                    Candidatura candidatura = new Candidatura();
                    candidatura.setUsuario(usuario);
                    candidatura.setPlataforma(plataforma);
                    candidatura.setTitulo(titulo.trim());
                    candidatura.setEmpresa(empresa.trim());
                    candidatura.setLink(link);
                    candidatura.setDataCandidatura(data);
                    candidatura.setDataAtualizacao(Instant.now());
                    candidatura.setStatus(STATUS_IMPORTADO);
                    candidaturaRepository.save(candidatura);

                    HistoricoStatus historico = new HistoricoStatus();
                    historico.setCandidatura(candidatura);
                    historico.setStatusAnterior(null);
                    historico.setStatusNovo(STATUS_IMPORTADO);
                    historicoStatusRepository.save(historico);
                    importadas++;
                }
            }

            if (linhasLidas == 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "O arquivo de candidaturas está vazio ou não contém registros.");
            }
            return new ImportacaoLinkedInResponse(importadas, duplicadas, ignoradas, List.copyOf(avisos));
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Não foi possível ler o arquivo enviado.");
        }
    }

    private List<ArquivoCsv> extrairCsvs(MultipartFile arquivo) throws IOException {
        byte[] bytes = arquivo.getBytes();
        String nome = arquivo.getOriginalFilename() == null ? "" : arquivo.getOriginalFilename().toLowerCase(Locale.ROOT);
        if (nome.endsWith(".csv")) {
            return List.of(new ArquivoCsv(nome, bytes));
        }
        if (!nome.endsWith(".zip") && !(bytes.length >= 2 && bytes[0] == 'P' && bytes[1] == 'K')) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Envie um arquivo .zip ou .csv exportado pelo LinkedIn.");
        }

        List<ArquivoCsv> encontrados = new ArrayList<>();
        long total = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String nomeEntrada = entry.getName();
                if (entry.isDirectory() || !nomeEntrada.toLowerCase(Locale.ROOT).endsWith(".csv")) continue;
                String nomeNormalizado = normalizar(nomeEntrada.substring(nomeEntrada.lastIndexOf('/') + 1));
                if (!nomeNormalizado.startsWith("jobapplications")) continue;

                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int lidos;
                while ((lidos = zip.read(buffer)) != -1) {
                    total += lidos;
                    if (total > LIMITE_DESCOMPACTADO) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                                "O conteúdo descompactado ultrapassa o limite de 20 MB.");
                    }
                    out.write(buffer, 0, lidos);
                }
                encontrados.add(new ArquivoCsv(nomeEntrada, out.toByteArray()));
            }
        }
        return encontrados;
    }

    private List<List<String>> lerCsv(byte[] bytes) {
        String conteudo = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
        if (!conteudo.isEmpty() && conteudo.charAt(0) == '\uFEFF') conteudo = conteudo.substring(1);
        char delimitador = detectarDelimitador(conteudo);
        List<List<String>> linhas = new ArrayList<>();
        List<String> linha = new ArrayList<>();
        StringBuilder campo = new StringBuilder();
        boolean aspas = false;

        for (int i = 0; i < conteudo.length(); i++) {
            char c = conteudo.charAt(i);
            if (c == '"') {
                if (aspas && i + 1 < conteudo.length() && conteudo.charAt(i + 1) == '"') {
                    campo.append('"');
                    i++;
                } else {
                    aspas = !aspas;
                }
            } else if (c == delimitador && !aspas) {
                linha.add(campo.toString());
                campo.setLength(0);
            } else if ((c == '\n' || c == '\r') && !aspas) {
                if (c == '\r' && i + 1 < conteudo.length() && conteudo.charAt(i + 1) == '\n') i++;
                linha.add(campo.toString());
                campo.setLength(0);
                if (linha.stream().anyMatch(v -> !v.isBlank())) linhas.add(linha);
                linha = new ArrayList<>();
            } else {
                campo.append(c);
            }
        }
        if (!campo.isEmpty() || !linha.isEmpty()) {
            linha.add(campo.toString());
            if (linha.stream().anyMatch(v -> !v.isBlank())) linhas.add(linha);
        }
        return linhas;
    }

    private char detectarDelimitador(String conteudo) {
        int virgulas = 0, pontoVirgulas = 0, tabs = 0;
        boolean aspas = false;
        for (int i = 0; i < conteudo.length() && conteudo.charAt(i) != '\n' && conteudo.charAt(i) != '\r'; i++) {
            char c = conteudo.charAt(i);
            if (c == '"') aspas = !aspas;
            else if (!aspas) {
                if (c == ',') virgulas++;
                else if (c == ';') pontoVirgulas++;
                else if (c == '\t') tabs++;
            }
        }
        if (tabs > virgulas && tabs > pontoVirgulas) return '\t';
        return pontoVirgulas > virgulas ? ';' : ',';
    }

    private Map<String, Integer> mapearColunas(List<String> cabecalho) {
        Map<String, Integer> mapa = new HashMap<>();
        for (int i = 0; i < cabecalho.size(); i++) mapa.put(normalizar(cabecalho.get(i)), i);
        return mapa;
    }

    private Integer coluna(Map<String, Integer> colunas, String... alternativas) {
        for (String alternativa : alternativas) {
            Integer indice = colunas.get(alternativa);
            if (indice != null) return indice;
        }
        return null;
    }

    private String normalizar(String valor) {
        return Normalizer.normalize(valor == null ? "" : valor.replace("\uFEFF", ""),
                        Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]", "");
    }

    private String valor(List<String> linha, int indice) {
        return indice >= 0 && indice < linha.size() && linha.get(indice) != null
                ? linha.get(indice).trim() : "";
    }

    private LocalDate parseData(String valor) {
        if (valor == null || valor.isBlank()) return null;
        String texto = valor.trim();
        try { return LocalDate.parse(texto); } catch (DateTimeParseException ignored) {}
        String[] formatos = {"M/d/uuuu", "MM/dd/uuuu", "d/M/uuuu", "dd/MM/uuuu",
                "M/d/uu", "MM/dd/uu", "d MMM uuuu", "MMM d, uuuu"};
        for (String formato : formatos) {
            try { return LocalDate.parse(texto, DateTimeFormatter.ofPattern(formato, Locale.ENGLISH)); }
            catch (DateTimeParseException ignored) {}
        }
        if (texto.length() >= 10) {
            try { return LocalDate.parse(texto.substring(0, 10)); } catch (DateTimeParseException ignored) {}
        }
        return null;
    }

    private String validarLinkOpcional(String link) {
        if (link == null || link.isBlank()) return null;
        try { return ValidacaoUrl.validarLink(link.trim()); }
        catch (RuntimeException ignored) { return null; }
    }

    private String chave(String link, String titulo, String empresa, LocalDate data) {
        if (link != null && !link.isBlank()) {
            String normalizado = link.trim().toLowerCase(Locale.ROOT)
                    .replaceFirst("^https?://", "")
                    .replaceFirst("^www\\.", "");
            int fragmento = normalizado.indexOf('#');
            if (fragmento >= 0) normalizado = normalizado.substring(0, fragmento);
            int query = normalizado.indexOf('?');
            if (query >= 0) normalizado = normalizado.substring(0, query);
            while (normalizado.endsWith("/")) normalizado = normalizado.substring(0, normalizado.length() - 1);
            return "url:" + normalizado;
        }
        return "dados:" + normalizar(titulo) + "|" + normalizar(empresa) + "|" + data;
    }

    private void adicionarAviso(List<String> avisos, String aviso) {
        if (avisos.size() < LIMITE_AVISOS) avisos.add(aviso);
    }

    private record ArquivoCsv(String nome, byte[] conteudo) {}
}
