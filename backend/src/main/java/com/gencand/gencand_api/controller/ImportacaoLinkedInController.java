package com.gencand.gencand_api.controller;

import com.gencand.gencand_api.dto.response.ImportacaoLinkedInResponse;
import com.gencand.gencand_api.security.UsuarioAtual;
import com.gencand.gencand_api.service.ImportacaoLinkedInService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RestController
@RequestMapping("/api/importacoes/linkedin")
@RequiredArgsConstructor
public class ImportacaoLinkedInController {

    private final ImportacaoLinkedInService service;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImportacaoLinkedInResponse> importar(
            @RequestPart("arquivo") MultipartFile arquivo,
            @UsuarioAtual UUID usuarioId) {
        return ResponseEntity.ok(service.importar(arquivo, usuarioId));
    }
}
