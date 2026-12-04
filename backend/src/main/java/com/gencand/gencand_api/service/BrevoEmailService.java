package com.gencand.gencand_api.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;

@Service
public class BrevoEmailService {

    private static final Logger log = LoggerFactory.getLogger(BrevoEmailService.class);
    private static final String ASSUNTO_CONFIRMACAO = "Confirme seu e-mail no GenCand";

    private final RestClient restClient;

    @Value("${app.brevo.url}")
    private String url;

    @Value("${app.brevo.api-key:}")
    private String apiKey;

    @Value("${app.brevo.remetente-email:}")
    private String remetenteEmail;

    @Value("${app.brevo.remetente-nome:GenCand}")
    private String remetenteNome;

    @Value("${app.frontend-url:http://localhost:5173}")
    private String frontendUrl;

    public BrevoEmailService(
            RestClient.Builder restClientBuilder,
            @Value("${app.brevo.timeout.connect:5s}") Duration connectTimeout,
            @Value("${app.brevo.timeout.read:10s}") Duration readTimeout) {

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .build();

        JdkClientHttpRequestFactory requestFactory =
                new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(readTimeout);

        this.restClient = restClientBuilder
                .requestFactory(requestFactory)
                .build();
    }

    public void enviarRecuperacaoSenha(String destinatario, String token) {
        enviarEmail(destinatario, token, "Recuperação de senha do GenCand",
                "/redefinir-senha?token=", "Redefinir minha senha",
                "Este link expira em uma hora. Se você não solicitou a recuperação, ignore esta mensagem.", false);
    }

    public void enviarConfirmacaoEmail(String destinatario, String token, boolean alteracao) {
        enviarEmail(destinatario, token,
                alteracao ? "Confirme seu novo e-mail no GenCand" : ASSUNTO_CONFIRMACAO,
                "/confirmar-email?token=", alteracao ? "Confirmar meu novo e-mail" : "Confirmar meu e-mail",
                alteracao
                        ? "Este link expira em 24 horas. Se você não solicitou a alteração, ignore esta mensagem."
                        : "Este link expira em 24 horas. Se você não criou uma conta, ignore esta mensagem.",
                alteracao);
    }

    private void enviarEmail(String destinatario, String token, String assunto,
                             String caminho, String textoLink, String aviso,
                             boolean incluirTipoAlteracao) {
        if (apiKey.isBlank() || remetenteEmail.isBlank()) {
            throw new IllegalStateException(
                    "Configure BREVO_API_KEY e BREVO_REMETENTE_EMAIL para enviar e-mails transacionais");
        }

        String link = frontendUrl.replaceAll("/+$", "") + caminho + token
                + (incluirTipoAlteracao ? "&tipo=alteracao" : "");

        Map<String, Object> corpo = Map.of(
                "sender", Map.of("name", remetenteNome, "email", remetenteEmail),
                "to", List.of(Map.of("email", destinatario)),
                "subject", assunto,
                "htmlContent", """
                        <p>Olá!</p>
                        <p>Acesse o link abaixo:</p>
                        <p><a href="%s">%s</a></p>
                        <p>%s</p>
                        """.formatted(link, textoLink, aviso)
        );

        restClient.post()
                .uri(url)
                .header("api-key", apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(corpo)
                .retrieve()
                .toBodilessEntity();

        // Log intencionalmente limitado ao assunto e remetente.
        log.info("E-mail enviado. Assunto: {}; Remetente: {}", assunto, remetenteEmail);
    }

    public void enviarResumoAlertas(String destinatario, String html) {
        if (apiKey.isBlank() || remetenteEmail.isBlank()) {
            log.warn("Resumo de alertas não enviado: serviço de e-mail não configurado.");
            return;
        }
        Map<String, Object> corpo = Map.of(
                "sender", Map.of("name", remetenteNome, "email", remetenteEmail),
                "to", List.of(Map.of("email", destinatario)),
                "subject", "Seu resumo de candidaturas — GenCand",
                "htmlContent", html
        );
        restClient.post().uri(url).header("api-key", apiKey)
                .contentType(MediaType.APPLICATION_JSON).body(corpo).retrieve().toBodilessEntity();
        log.info("Resumo de alertas enviado.");
    }
}
