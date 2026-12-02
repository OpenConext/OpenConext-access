package access.manage;

import com.nimbusds.jose.util.IOUtils;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.UnknownHttpStatusCodeException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

public class ResilientErrorHandler implements RestClient.ResponseSpec.ErrorHandler {

    private final ObjectMapper objectMapper;

    public ResilientErrorHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void handle(HttpRequest request, ClientHttpResponse response) throws IOException {
        String responseBody = IOUtils.readInputStreamToString(response.getBody());
        Map<String, Object> errorMap = this.objectMapper.readValue(responseBody, new TypeReference<>() {
        });
        if (ignoreError(errorMap)) {
            //ignore this exception, as nothing is changed are wrong
            return;
        }
        HttpStatusCode statusCode = response.getStatusCode();
        String statusText = response.getStatusText();
        byte[] body = responseBody.getBytes(StandardCharsets.UTF_8);
        if (statusCode.is4xxClientError()) {
            throw HttpClientErrorException.create(statusCode, statusText, response.getHeaders(), body, StandardCharsets.UTF_8);
        } else if (statusCode.is5xxServerError()) {
            throw HttpServerErrorException.create(statusCode, statusText, response.getHeaders(), body, StandardCharsets.UTF_8);
        }
        throw new UnknownHttpStatusCodeException(statusCode.value(), statusText, response.getHeaders(), body, StandardCharsets.UTF_8);
    }

    protected static boolean ignoreError(Map<String, Object> errorMap) {
        return errorMap.containsKey("validations") && ((String) errorMap.get("validations")).contains("No data is changed");
    }

}
