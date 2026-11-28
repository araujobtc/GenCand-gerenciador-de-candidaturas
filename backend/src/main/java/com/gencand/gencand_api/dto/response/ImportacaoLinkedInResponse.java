package com.gencand.gencand_api.dto.response;

import java.util.List;

public record ImportacaoLinkedInResponse(
        int importadas,
        int duplicadas,
        int ignoradas,
        List<String> avisos
) {}
