alter table usuario
    add column email_pendente text;

alter table token_usuario
    drop constraint ck_token_tipo;

alter table token_usuario
    add constraint ck_token_tipo
    check (tipo in ('RECUPERAR_SENHA', 'CONFIRMAR_EMAIL', 'ALTERAR_EMAIL'));
