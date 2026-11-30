#!/usr/bin/env bash
# Despliega las funciones Lambda y las conecta con SQS.
#   - procesar-compras : consumidor de compras-queue (event source mapping)
#   - jwt-authorizer   : Lambda Authorizer para AWS API Gateway (opcional)
#
# Variables:
#   AWS_REGION       (us-east-1)
#   JWT_SECRET       (obligatoria, el mismo de los microservicios)
#   COMPRAS_API_URL  (ej: http://<IP_EC2>:8080 ; si se omite, la Lambda no hace el callback)
#   LAMBDA_ROLE_ARN  (por defecto arn:aws:iam::<cuenta>:role/LabRole de AWS Academy)
#   JAR              (target/lambda-compras.jar)
set -euo pipefail

AWS_REGION="${AWS_REGION:-us-east-1}"
export AWS_DEFAULT_REGION="$AWS_REGION"
JAR="${JAR:-target/lambda-compras.jar}"
QUEUE_NAME="${QUEUE_NAME:-compras-queue}"
TABLE_NAME="${TABLE_NAME:-compras-procesadas}"
: "${JWT_SECRET:?Definir JWT_SECRET}"
COMPRAS_API_URL="${COMPRAS_API_URL:-}"

ACCOUNT_ID=$(aws sts get-caller-identity --query Account --output text)
ROLE_ARN="${LAMBDA_ROLE_ARN:-arn:aws:iam::${ACCOUNT_ID}:role/LabRole}"
echo "Cuenta: $ACCOUNT_ID | Rol: $ROLE_ARN | Region: $AWS_REGION"

[ -f "$JAR" ] || { echo "No existe $JAR (ejecuta mvn package)"; exit 1; }

# deploy_function <nombre> <handler> <memoria> <timeout> <archivo-env-json>
deploy_function() {
  local name=$1 handler=$2 memory=$3 timeout=$4 envfile=$5
  if aws lambda get-function --function-name "$name" >/dev/null 2>&1; then
    echo "==> Actualizando codigo de $name"
    aws lambda update-function-code --function-name "$name" --zip-file "fileb://$JAR" >/dev/null
    aws lambda wait function-updated --function-name "$name"
    aws lambda update-function-configuration --function-name "$name" \
      --handler "$handler" --memory-size "$memory" --timeout "$timeout" \
      --environment "file://$envfile" >/dev/null
    aws lambda wait function-updated --function-name "$name"
  else
    echo "==> Creando funcion $name"
    aws lambda create-function --function-name "$name" \
      --runtime java21 --architectures x86_64 \
      --handler "$handler" --role "$ROLE_ARN" \
      --memory-size "$memory" --timeout "$timeout" \
      --zip-file "fileb://$JAR" \
      --environment "file://$envfile" \
      --tags Proyecto=EP3-JVY0101 >/dev/null
    aws lambda wait function-active-v2 --function-name "$name"
  fi
}

TMP=$(mktemp -d)
cat > "$TMP/procesar.json" <<JSON
{ "Variables": {
    "TABLE_NAME": "${TABLE_NAME}",
    "COMPRAS_API_URL": "${COMPRAS_API_URL}",
    "JWT_SECRET": "${JWT_SECRET}",
    "JAVA_TOOL_OPTIONS": "-XX:+TieredCompilation -XX:TieredStopAtLevel=1"
} }
JSON
cat > "$TMP/authorizer.json" <<JSON
{ "Variables": {
    "JWT_SECRET": "${JWT_SECRET}",
    "JAVA_TOOL_OPTIONS": "-XX:+TieredCompilation -XX:TieredStopAtLevel=1"
} }
JSON

deploy_function procesar-compras "com.example.lambda.ProcesarCompraHandler::handleRequest" 512 30 "$TMP/procesar.json"
deploy_function jwt-authorizer   "com.example.lambda.JwtAuthorizerHandler::handleRequest"  256 10 "$TMP/authorizer.json"
rm -rf "$TMP"

echo "==> Conectando SQS ($QUEUE_NAME) -> Lambda procesar-compras"
QUEUE_URL=$(aws sqs get-queue-url --queue-name "$QUEUE_NAME" --query QueueUrl --output text)
QUEUE_ARN=$(aws sqs get-queue-attributes --queue-url "$QUEUE_URL" --attribute-names QueueArn \
  --query Attributes.QueueArn --output text)
UUID=$(aws lambda list-event-source-mappings --function-name procesar-compras \
  --event-source-arn "$QUEUE_ARN" --query 'EventSourceMappings[0].UUID' --output text)
if [ "$UUID" = "None" ] || [ -z "$UUID" ]; then
  aws lambda create-event-source-mapping --function-name procesar-compras \
    --event-source-arn "$QUEUE_ARN" \
    --batch-size 10 --maximum-batching-window-in-seconds 2 \
    --function-response-types ReportBatchItemFailures \
    --scaling-config MaximumConcurrency=5 >/dev/null
  echo "Trigger SQS creado"
else
  aws lambda update-event-source-mapping --uuid "$UUID" --enabled \
    --batch-size 10 --maximum-batching-window-in-seconds 2 \
    --function-response-types ReportBatchItemFailures \
    --scaling-config MaximumConcurrency=5 >/dev/null
  echo "Trigger SQS existente actualizado ($UUID)"
fi

echo "==> Prueba del authorizer (sin token => isAuthorized=false)"
aws lambda invoke --function-name jwt-authorizer \
  --cli-binary-format raw-in-base64-out \
  --payload file://events/authorizer-sin-token.json /tmp/authorizer-out.json >/dev/null
cat /tmp/authorizer-out.json; echo

aws lambda list-event-source-mappings --function-name procesar-compras \
  --query 'EventSourceMappings[].{Cola:EventSourceArn,Estado:State,Lote:BatchSize}' --output table
