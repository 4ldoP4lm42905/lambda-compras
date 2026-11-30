package com.example.lambda.store;

import com.example.lambda.model.CompraEvento;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/** Persiste el resultado del procesamiento en la tabla DynamoDB (variable TABLE_NAME). */
public class DynamoCompraStore implements CompraStore {

    private final DynamoDbClient dynamo;
    private final String tableName;

    public DynamoCompraStore(DynamoDbClient dynamo, String tableName) {
        this.dynamo = dynamo;
        this.tableName = tableName;
    }

    /** Region y credenciales las entrega el runtime de Lambda (rol LabRole). */
    public static DynamoCompraStore fromEnv() {
        String table = System.getenv().getOrDefault("TABLE_NAME", "compras-procesadas");
        DynamoDbClient client = DynamoDbClient.builder()
                .httpClient(UrlConnectionHttpClient.create())
                .build();
        return new DynamoCompraStore(client, table);
    }

    @Override
    public boolean guardar(CompraEvento e, String estado, long puntos, String messageId) {
        Map<String, AttributeValue> item = new HashMap<>();
        item.put("idCompra", AttributeValue.fromN(String.valueOf(e.getIdCompra())));
        item.put("idUsuario", AttributeValue.fromN(String.valueOf(e.getIdUsuario())));
        item.put("emailUsuario", AttributeValue.fromS(e.getEmailUsuario() == null ? "" : e.getEmailUsuario()));
        item.put("idVideojuego", AttributeValue.fromN(String.valueOf(e.getIdVideojuego())));
        item.put("montoTotal", AttributeValue.fromN(String.valueOf(e.getMontoTotal())));
        item.put("puntos", AttributeValue.fromN(String.valueOf(puntos)));
        item.put("estado", AttributeValue.fromS(estado));
        item.put("fechaCompra", AttributeValue.fromS(String.valueOf(e.getFechaCompra())));
        item.put("procesadoEn", AttributeValue.fromS(Instant.now().toString()));
        item.put("messageId", AttributeValue.fromS(messageId));
        try {
            dynamo.putItem(PutItemRequest.builder()
                    .tableName(tableName)
                    .item(item)
                    .conditionExpression("attribute_not_exists(idCompra)")
                    .build());
            return true;
        } catch (ConditionalCheckFailedException dup) {
            return false;
        }
    }
}
