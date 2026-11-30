# lambda-compras (FaaS)

Funciones **AWS Lambda en Java 21** del sistema:

| Función | Handler | Trigger | Qué hace |
|---|---|---|---|
| `procesar-compras` | `com.example.lambda.ProcesarCompraHandler::handleRequest` | **SQS `compras-queue`** | Consume los eventos `CompraCreada` de ms-compras, calcula puntos de fidelización, guarda en **DynamoDB** y avisa a ms-compras (`PROCESADA` / `RECHAZADA`) |
| `jwt-authorizer` | `com.example.lambda.JwtAuthorizerHandler::handleRequest` | **AWS API Gateway** (HTTP API) | Lambda Authorizer: valida el JWT HS256 antes de que la petición llegue a EC2 |

## Requerimiento funcional que resuelve

Al comprar un videojuego, el cliente **no debe esperar** el post-procesamiento (registro contable,
puntos, notificación). ms-compras responde `201 PENDIENTE` de inmediato y deja el trabajo en la cola;
la Lambda lo procesa de forma asíncrona y escala sola según la cantidad de mensajes.

```
ms-compras (productor) ──► SQS compras-queue ──► Lambda procesar-compras (consumidor)
                              │ 3 fallos                 ├──► DynamoDB compras-procesadas
                              ▼                          └──► PATCH /api/compras/{id}/estado (JWT rol SERVICE)
                         SQS compras-dlq                       vía API Gateway → ms-compras
```

## Buenas prácticas FaaS aplicadas

- **Partial batch response** (`ReportBatchItemFailures`): si falla 1 mensaje de un lote de 10, solo ese se reintenta.
- **DLQ** tras 3 intentos (`maxReceiveCount=3`): ningún mensaje se pierde.
- **Idempotencia**: `PutItem` con `attribute_not_exists(idCompra)` → un mensaje duplicado no se procesa dos veces.
- **Visibility timeout (60 s) > timeout de la función (30 s)**.
- Clientes AWS creados en el constructor (se reutilizan en *warm starts*), cliente HTTP liviano
  (`url-connection-client`) y `TieredStopAtLevel=1` para reducir el *cold start*.
- Concurrencia máxima del trigger acotada (`MaximumConcurrency=5`) para no saturar ms-compras.
- Sin credenciales en el código: usa el rol `LabRole` de AWS Academy.

## Variables de entorno

| Función | Variable | Descripción |
|---|---|---|
| procesar-compras | `TABLE_NAME` | `compras-procesadas` |
| procesar-compras | `COMPRAS_API_URL` | `http://<IP_EC2>:8080` (API Gateway). Vacío = sin callback |
| ambas | `JWT_SECRET` | Mismo secreto que los microservicios |

## Desplegar manualmente (AWS Academy)

```bash
# 1. Credenciales: Learner Lab > AWS Details > AWS CLI  (copiar en ~/.aws/credentials)
mvn -B package                                    # genera target/lambda-compras.jar
./scripts/provision-cloud.sh                      # SQS + DLQ + DynamoDB (idempotente)
JWT_SECRET='<secreto>' COMPRAS_API_URL='http://<IP_EC2>:8080' ./scripts/deploy-lambda.sh
```

## Probar

```bash
# Invocación directa con un evento SQS de ejemplo
aws lambda invoke --function-name procesar-compras --cli-binary-format raw-in-base64-out \
  --payload file://events/sqs-compra.json out.json && cat out.json

# Extremo a extremo: productor -> cola -> Lambda -> DynamoDB
URL=$(aws sqs get-queue-url --queue-name compras-queue --query QueueUrl --output text)
aws sqs send-message --queue-url "$URL" --message-body '{"idCompra":1234,"idUsuario":1,"idVideojuego":5,"montoTotal":25000}'
aws dynamodb get-item --table-name compras-procesadas --key '{"idCompra":{"N":"1234"}}'
aws logs tail /aws/lambda/procesar-compras --since 5m
```

## CI/CD

`.github/workflows/ci-cd.yml`: **tests → provisión SQS/DLQ/DynamoDB → despliegue de funciones y trigger → prueba e2e (envía un mensaje y lo busca en DynamoDB)**.
Secrets: `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`, `AWS_SESSION_TOKEN`, `JWT_SECRET`, `EC2_HOST`.
