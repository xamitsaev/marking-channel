package org.example;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.concurrent.TimedSemaphore;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.example.CrptApi.CrptApiAppConstants.DOCUMENT_CREATE_ENDPOINT;
import static org.example.CrptApi.CrptApiAppConstants.DOCUMENT_CREATE_HOST;

public class CrptApi {
    private final HttpClient httpClient;
    private final TimedSemaphore available;
    private final ObjectMapper objectMapper;

    CrptApi(Integer requestLimit, Long timeUnitInSeconds) {
        this.httpClient = HttpClient.newBuilder().build();
        this.objectMapper = getConfiguredObjectMapper();
        this.available = new TimedSemaphore(timeUnitInSeconds, TimeUnit.SECONDS, requestLimit);
    }

    public void createDocForIntroducing(Doc document, String signature, String token)
            throws InterruptedException, JsonProcessingException {
        available.acquire();
        var requestBody = createDocRequestBodyDto(document, signature);
        var response = sendDocForIntroducingInMarkingChannel(requestBody, token);
        handleResponseStatus(response);
    }

    private void handleResponseStatus(CreateDocResponseDto response) {
        if (StringUtils.isNotBlank(response.code)) {
            String msg = String.format("Запрос единого метода создания документов вернул ошибку. Code:(%s)", response.code);
            throw new CreateDocForIntroducingBusinessException(msg);
        }
    }

    private CreateDocRequestDto createDocRequestBodyDto(Doc document ,String signature) throws JsonProcessingException {
        var docRequestBody = new CreateDocRequestBodyDto(
                DocumentFormat.MANUAL,
                convertToJsonWithShielding(document),
                null,
                signature,
                DocumentType.LP_INTRODUCE_GOODS
        );
        return new CreateDocRequestDto(null, docRequestBody);
    }

    private String convertToJsonWithShielding(Doc document) throws JsonProcessingException {
        var asString = objectMapper.writeValueAsString(document);
        byte[] asStringBytes = asString.getBytes(StandardCharsets.UTF_8);
        return Base64.getEncoder().encodeToString(asStringBytes);
    }

    private CreateDocResponseDto sendDocForIntroducingInMarkingChannel(CreateDocRequestDto createDocRequestDto, String bearerToken) {
        try {
            var body = objectMapper.writeValueAsString(createDocRequestDto);

            var request = HttpRequest.newBuilder()
                    .uri(URI.create(DOCUMENT_CREATE_HOST + DOCUMENT_CREATE_ENDPOINT))
                    .headers(getHeaders(bearerToken))
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            var response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            return objectMapper.readValue(response.body(), CreateDocResponseDto.class);
        } catch (Exception exception) {
            String msg = String.format("В процессе выполнение запроса единого метода создания документов возникло исключение.");
            throw new CreateDocForIntroducingClientException(msg);
        }
    }


    //-----------------------------------------------------------------
    private static ObjectMapper getConfiguredObjectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        return mapper;
    }


    //-----------------------------------------------------------------
    static class CreateDocForIntroducingBusinessException extends RuntimeException {
        CreateDocForIntroducingBusinessException(String message) {
            super(message);
        }
    }

    static class CreateDocForIntroducingClientException extends RuntimeException {
        CreateDocForIntroducingClientException(String message) {
            super(message);
        }
    }


    //-----------------------------------------------------------------

    private String[] getHeaders(String BearerToken) {
        return new String[]{
                "content-type", "application/json",
                "Authorization", BearerToken
        };
    }


    public static class CrptApiAppConstants {
        public static final String DOCUMENT_CREATE_ENDPOINT = "/api/v3/lk/documents/create";
        public static final String DOCUMENT_CREATE_HOST = "https://ismp.crpt.ru";
    }


    //-------------------------------------------------------------------

    public record CreateDocRequestDto(
            String pg,
            CreateDocRequestBodyDto body
    ) {
    }

    public record CreateDocResponseDto(
            String value,
            String code,
            String error_message,
            String description
    ) {
    }

    public record CreateDocRequestBodyDto(
            DocumentFormat documentFormat,
            String product_document,
            Integer product_group,
            String signature,
            DocumentType documentType
    ) {

    }

    public enum DocumentFormat {
        MANUAL,
        XML,
        CSV
    }

    public enum DocumentType {
        LP_INTRODUCE_GOODS,
        LP_INTRODUCE_GOODS_CSV,
        LP_INTRODUCE_GOODS_XML
    }

    public record Doc(
            DocDescription description,
            String doc_id,
            String doc_status,
            String doc_type,
            String importRequest,
            String owner_inn,
            String participant_inn,
            String production_date,
            String production_type,
            List<DocProduct> products,
            String reg_date,
            String reg_number
    ) {
    }

    public record DocProduct(
            String certificate_document,
            String certificate_document_date,
            String certificate_document_number,
            String owner_inn,
            String producer_inn,
            String production_date,
            String tnved_code,
            String uit_code,
            String uitu_code
    ) {
    }

    public record DocDescription(
            String participantInn
    ) {
    }
}
