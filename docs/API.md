# API SkyNet

Documentação baseada nos controllers, DTOs, serviços e configuração de segurança do código atual. URL local `http://localhost:8080`. A API usa JSON nas rotas com corpo, com formatos próprios para envio e reprodução de vídeos. Datas de ocorrência usam `yyyy-MM-dd`. Filtros do dashboard recebem data e hora ISO local, por exemplo `2026-10-21T14:30:00`, sem fuso horário.

## Acesso e respostas gerais

- `POST /auth/login` e `POST /auth/register` são públicos. Todas as outras rotas abaixo exigem `Authorization: Bearer <token>`; não há regra de papel específica por rota.
- `OPTIONS /**` está liberado para CORS. Os caminhos técnicos `/swagger-ui/**`, `/swagger-ui.html` e `/v3/api-docs/**` são públicos. O OpenAPI está habilitado e inclui o grupo `v1`.
- Os controllers de autenticação retornam `400` em erros tratados e `200` em sucesso. A criação de ocorrência retorna `201`; a exclusão, `204`; as demais operações bem-sucedidas retornam `200`.
- Falhas não tratadas, como IDs inexistentes em ocorrências, não têm um contrato JSON de erro definido neste projeto. Não presuma um código ou formato de erro estável nesses casos.

## Autenticação

| Método e caminho | Corpo | Sucesso | Observações |
| --- | --- | --- | --- |
| `POST /auth/register` | `{ "username": "ana", "password": "senha", "role": "USER", "email": "ana@example.com" }` | `200`, sem corpo | `role`: `ADMIN` ou `USER`. E-mail já cadastrado: `400` sem corpo. Outras exceções tratadas: `400` com texto. Não há restrições Bean Validation declaradas nos campos, embora o controller use `@Valid`. |
| `POST /auth/login` | `{ "email": "ana@example.com", "password": "senha" }` | `200` com `token`, `username`, `email`, `status` (`"Ok"`) | Credenciais inválidas ou outra exceção tratada: `400` com o texto `Usuário ou senha inválidos`. |

Exemplo de resposta de login:

```json
{ "token": "<jwt>", "username": "ana", "email": "ana@example.com", "status": "Ok" }
```

O JWT usa o e-mail como sujeito, emissor `auth-api` e validade de duas horas. A propriedade de configuração se chama `api.security.toker.secret` (grafia usada no código) e lê `JWT_SECRET`.

## Usuários

| Método e caminho | Sucesso | Observações |
| --- | --- | --- |
| `GET /user/all` | `200`, lista de entidades `User` | Qualquer usuário autenticado pode consultar. A serialização atual inclui `id`, `username`, `password` (hash), `email`, `active` e propriedades derivadas de `UserDetails`; `role` e `occurrences` têm `@JsonIgnore`. Uma exceção tratada retorna `400` com o texto `Usuário ou senha inválidos`. **A exposição do hash de senha é um problema de segurança no comportamento atual.** |

## Ocorrências

Formato de `OccurrenceDTO` usado em leitura e escrita:

```json
{ "id": 1, "description": "Queda", "reliable": 0.87, "date": "2026-10-21", "userId": 1 }
```

`id` é gerado pelo banco na criação. Envie `description` (texto), `reliable` (número) e `date` (data) ao criar ou editar. O dono é definido pelo login na criação e `userId` é retornado na leitura. Ocorrências antigas sem dono retornam `userId` nulo.

| Método e caminho | Entrada | Sucesso | Comportamento |
| --- | --- | --- | --- |
| `GET /occurrence` | — | `200`, `OccurrenceDTO[]` | Lista todas. |
| `GET /occurrence/{id}` | `id`: inteiro longo | `200`, `OccurrenceDTO` | Busca pelo ID. |
| `POST /occurrence` | `OccurrenceDTO` no corpo | `201`, `OccurrenceDTO` | Cria a ocorrência para o usuário autenticado. |
| `PUT /occurrence/{id}` | `id` e `OccurrenceDTO` no corpo | `200`, `OccurrenceDTO` | O dono pode editar descrição, confiabilidade e data. Outros usuários recebem `404`. |
| `DELETE /occurrence/{id}` | `id`: inteiro longo | `204`, sem corpo | O dono pode excluir a ocorrência. Outros usuários recebem `404`. |
| `GET /occurrence/periodo` | `dataInicial` e `dataFinal` obrigatórios, `yyyy-MM-dd` | `200`, `OccurrenceDTO[]` | Busca intervalo inclusivo de datas. |
| `GET /occurrence/motivo` | `motivo` obrigatório | `200`, `OccurrenceDTO[]` | Compara com `description` inteira, ignorando maiúsculas/minúsculas. |
| `GET /occurrence/motivo/parcial` | `trechoMotivo` obrigatório | `200`, `OccurrenceDTO[]` | Procura trecho de `description`, ignorando maiúsculas/minúsculas. |

Exemplos:

```bash
curl -H "Authorization: Bearer <jwt>" "http://localhost:8080/occurrence/periodo?dataInicial=2026-10-01&dataFinal=2026-10-21"
curl -H "Authorization: Bearer <jwt>" "http://localhost:8080/occurrence/motivo/parcial?trechoMotivo=queda"
```

### Vídeos de ocorrências

| Método e caminho | Entrada | Sucesso |
| --- | --- | --- |
| `POST /occurrence/{id}/video` | `multipart/form-data`, campo `video` com um MP4 de até 100 MB | `201`, sem corpo |
| `GET /occurrence/{id}/video` | `Authorization: Bearer <token>`, com `Range: bytes=...` opcional | `200` com MP4 completo ou `206` com o intervalo solicitado |

Só o dono pode acessar o vídeo. A API responde `404` para outra conta, ocorrência inexistente ou vídeo ausente na leitura. Um segundo envio retorna `409`. O vídeo é transmitido pela API com `Cache-Control: private, no-store`.

```bash
curl -H "Authorization: Bearer <jwt>" -F "video=@trecho.mp4" http://localhost:8080/occurrence/1/video
curl -H "Authorization: Bearer <jwt>" -o trecho.mp4 http://localhost:8080/occurrence/1/video
```

## Dashboard

Cada operação da tabela existe sob **dois prefixos equivalentes**: `/dashboard` e `/api/dashboard`. Por exemplo, `GET /dashboard/summary` e `GET /api/dashboard/summary`. Assim, as 12 linhas representam 24 rotas HTTP. Todos os parâmetros de consulta listados são opcionais, salvo indicação contrária. `startDate` e `endDate` aceitam data e hora ISO local. Nas operações que usam o filtro comum, a ausência de ambas seleciona as últimas 24 horas; a ausência de uma delas forma uma janela de 24 horas a partir da outra. Como as ocorrências guardam apenas `LocalDate`, o serviço as compara pela meia-noite da data, sem precisão horária.

| Sufixo `GET` | Parâmetros de consulta | Resposta `200` | Implementação atual |
| --- | --- | --- | --- |
| `/summary` | `startDate`, `endDate`, `cameraId`, `regionId` | `DashboardSummaryDTO` | Totais por severidade e câmeras; `regionId` é ignorado. |
| `/events-by-type` | `startDate`, `endDate`, `cameraId`, `regionId`, `severity` | `EventTypeChartDTO[]` | Agrupa por `description`; filtra severidade; `regionId` é ignorado. |
| `/events-timeline` | `startDate`, `endDate`, `groupBy` (padrão `DAY`), `cameraId`, `regionId`, `eventType`, `severity` | `EventTimelineDTO[]` | `groupBy`: `HOUR`, `DAY`, `WEEK`, `MONTH`; `regionId`, `eventType` e `severity` são ignorados. `HOUR` usa `00`, pois a ocorrência não armazena hora. |
| `/recent-events` | `limit` (padrão `10`, teto `100`), `severity`, `cameraId`, `regionId` | `RecentEventDTO[]` | Ordena por data e filtra severidade; `cameraId` e `regionId` são ignorados. |
| `/critical-alerts` | `status`, `startDate`, `endDate`, `limit` (padrão `20`) | `CriticalAlertDTO[]` | Retorna sempre `[]`; filtros ainda não implementados. |
| `/cameras-status` | — | `CameraStatusDTO[]` | Retorna as câmeras cadastradas com valores calculados ou padrão. |
| `/heatmap` | `startDate`, `endDate`, `eventType`, `severity`, `regionId` | `HeatmapPointDTO[]` | Agrupa todas as ocorrências com câmera por ID da câmera; ignora filtros; coordenadas são `0.0`. |
| `/regions-risk-ranking` | `startDate`, `endDate` | `RegionRiskDTO[]` | Retorna uma linha `GLOBAL` baseada no total geral; ignora datas. |
| `/operational-kpis` | `startDate`, `endDate` | `OperationalKpiDTO` | Calcula métricas simplificadas com todas as ocorrências; ignora datas. |
| `/human-review` | `startDate`, `endDate`, `reviewerId` | Objeto JSON | `{ "totalReviewed": 0, "pendingReview": <total de ocorrências> }`; ignora filtros. |
| `/privacy-compliance` | — | Objeto JSON | `{ "totalAnonymizedEvents": 0, "eventsWithoutAnonymizedSnapshot": <total de ocorrências> }`. |
| `/model-performance` | `startDate`, `endDate`, `modelVersion` | Objeto JSON | `totalDetections`, `averageConfidence` e `todo: "Model telemetry not available in current schema"`; ignora filtros. |

### Campos das respostas do dashboard

| Tipo | Campos |
| --- | --- |
| `DashboardSummaryDTO` | `totalEvents`, `criticalEvents`, `mediumEvents`, `lowEvents`, `activeCameras`, `inactiveCameras`, `averageConfidence`, `averageResponseTimeSeconds`, `mostDetectedEventType`, `mostCriticalRegion`, `lastEventDateTime` |
| `EventTypeChartDTO` | `eventType`, `eventTypeLabel`, `total`, `percentage` |
| `EventTimelineDTO` | `period`, `totalEvents`, `criticalEvents`, `mediumEvents`, `lowEvents` |
| `RecentEventDTO` | `id`, `eventType`, `eventTypeLabel`, `severity`, `confidence`, `cameraId`, `cameraName`, `regionId`, `regionName`, `detectedAt`, `status`, `reviewedByHuman`, `snapshotUrl`, `anonymizedSnapshotUrl` |
| `CriticalAlertDTO` | `alertId`, `eventId`, `title`, `description`, `severity`, `eventType`, `cameraName`, `regionName`, `detectedAt`, `elapsedTimeSeconds`, `status`, `requiresHumanReview`, `notificationSent`, `notificationChannels` |
| `CameraStatusDTO` | `cameraId`, `cameraName`, `regionName`, `status`, `lastFrameAt`, `lastEventAt`, `totalEventsToday`, `criticalEventsToday`, `averageConfidenceToday`, `streamIdentifier`, `healthScore` |
| `HeatmapPointDTO` | `latitude`, `longitude`, `weight`, `totalEvents`, `criticalEvents`, `regionId`, `regionName`, `cameraId`, `cameraName` |
| `RegionRiskDTO` | `regionId`, `regionName`, `totalEvents`, `criticalEvents`, `averageConfidence`, `riskScore`, `riskLevel`, `mostCommonEventType` |
| `OperationalKpiDTO` | `totalProcessedFrames`, `totalDetectedEvents`, `detectionRate`, `averageInferenceLatencyMs`, `averageConfidence`, `falsePositiveRate`, `humanReviewRate`, `criticalAlertResolutionAverageSeconds`, `notificationsSent`, `modelVersion`, `modelHash` |

`severity` aceita texto nos filtros, mas o serviço classifica as ocorrências pelo campo `reliable`: `LOW` se `>= 0.8`, `MEDIUM` se `>= 0.5` e `CRITICAL` abaixo de `0.5` (inclusive valor ausente). O enum `EventSeverity` também declara `HIGH`, mas essa classificação não é produzida pelo serviço. Vários campos do dashboard são valores fixos, `null` ou aproximações; consulte a coluna “Implementação atual” antes de usá-los como indicadores operacionais.

Exemplo:

```bash
curl -H "Authorization: Bearer <jwt>" "http://localhost:8080/api/dashboard/events-timeline?startDate=2026-10-01T00:00:00&endDate=2026-10-22T00:00:00&groupBy=DAY"
```

## Limites conhecidos

- Não há endpoints de CRUD de câmeras, regiões, alertas, revisão humana ou modelos neste código. Suas representações no dashboard não significam que essas operações existam.
- O DTO de ocorrência não aceita `cameraId`, embora a entidade tenha associação com câmera. A API atual não permite criar essa associação por HTTP.
- O Swagger descreve os endpoints existentes automaticamente, mas nem todas as condições de erro e limitações do serviço estão anotadas nele.
