# SkyNet

Backend REST para registrar ocorrências de monitoramento e consultar indicadores de um dashboard. O projeto usa Java 17, Spring Boot 3.4.4, Spring Security, JWT, Spring Data JPA, PostgreSQL e Gradle. A visão computacional é um objetivo do projeto; este repositório contém a API e não inclui processamento de vídeo ou inferência de modelos.

## Executar localmente

1. Instale Java 17 e PostgreSQL. Crie o banco `skyNet`.
2. Configure a conexão em `src/main/resources/application.properties` (`spring.datasource.url`, `spring.datasource.username` e `spring.datasource.password`). Configure a variável de ambiente `JWT_SECRET` com uma chave própria.
3. Na raiz do projeto, execute `./gradlew bootRun` (Linux/macOS) ou `.\gradlew.bat bootRun` (Windows).

A API usa `http://localhost:8080`. O Hibernate está configurado com `spring.jpa.hibernate.ddl-auto=update`; portanto, atualiza o esquema ao iniciar. A origem CORS configurada é `http://localhost:4200`.

## Autenticação

Registre um usuário em `POST /auth/register` e obtenha um JWT em `POST /auth/login`. Envie `Authorization: Bearer <token>` nas demais rotas. O token expira após duas horas. O cadastro aceita `role` como `ADMIN` ou `USER`; a implementação atual permite que qualquer cliente escolha esse papel no cadastro. A segurança exige autenticação nas demais rotas, sem restrições de papel por endpoint.

## Endpoints

| Grupo | Rotas |
| --- | --- |
| Autenticação | `POST /auth/login`, `POST /auth/register` |
| Usuários | `GET /user/all` |
| Ocorrências | `GET /occurrence`, `GET /occurrence/{id}`, `POST /occurrence`, `PUT /occurrence/{id}`, `DELETE /occurrence/{id}`, `GET /occurrence/periodo`, `GET /occurrence/motivo`, `GET /occurrence/motivo/parcial` |
| Vídeos | `POST /occurrence/{id}/video`, `GET /occurrence/{id}/video` |
| Dashboard | 12 operações `GET` disponíveis tanto em `/dashboard/...` quanto em `/api/dashboard/...` |

Os parâmetros, corpos, respostas, exemplos e limites conhecidos das rotas estão em [docs/API.md](docs/API.md).

Com a aplicação em execução, a interface Swagger fica em `http://localhost:8080/swagger-ui/index.html` e o OpenAPI em `http://localhost:8080/v3/api-docs` (grupo `v1`: `/v3/api-docs/v1`).

## Vídeos de ocorrências

O backend admite um MP4 de até 100 MB por ocorrência. O dono pode anexar e reproduzir o vídeo com o mesmo JWT usado nas demais rotas. [Rotas e exemplos](docs/API.md#vídeos-de-ocorrências)

O arquivo `infra/occurrence-video.yml` cria um bucket privado e uma chave KMS. Informe o ARN da função IAM usada pelo backend na mesma conta e use a região em que deseja guardar os vídeos.

```powershell
aws cloudformation deploy --template-file infra/occurrence-video.yml --stack-name skynet-occurrence-video --region '<regiao>' --parameter-overrides 'BackendRoleArn=<arn-da-funcao>'
aws cloudformation describe-stacks --stack-name skynet-occurrence-video --region '<regiao>' --query 'Stacks[0].Outputs' --output table
```

Configure `SKYNET_VIDEO_BUCKET`, `SKYNET_VIDEO_REGION` e `SKYNET_VIDEO_KMS_KEY_ARN` a partir das saídas da pilha. Configure também `JWT_SECRET` com um segredo aleatório de pelo menos 32 bytes e publique a API por HTTPS. Execute o backend com a função IAM informada à pilha. Sem as três variáveis de armazenamento, as rotas de vídeo ficam indisponíveis e as demais rotas continuam operando.

O objeto é identificado pelo ID da ocorrência. Excluir a ocorrência bloqueia o acesso ao vídeo pela API e preserva o arquivo no S3. O bucket e a chave também são preservados quando a pilha é removida.

## Verificação

Execute `./gradlew test` ou `.\gradlew.bat test`. A verificação do contexto Spring usa o PostgreSQL configurado. Execute apenas os testes do vídeo com `./gradlew test --tests '*OccurrenceVideoServiceTest'`.
