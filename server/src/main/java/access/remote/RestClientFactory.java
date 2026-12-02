package access.remote;

import access.manage.BearerTokenInterceptor;
import access.manage.JSONHeaderInterceptor;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClientBuilder;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.apache.hc.core5.util.Timeout;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.BufferingClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.http.client.support.BasicAuthenticationInterceptor;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;

public class RestClientFactory {

    private RestClientFactory() {
    }

    public static RestClient buildRestClient(String bearerToken) {
        return buildRestClient(null, null, null, bearerToken);
    }

    public static RestClient buildRestClient(String user, String password) {
        return buildRestClient(null, user, password, null);
    }

    /**
     * @param errorHandler optional handler for 4xx / 5xx responses. When null the RestClient default is used,
     *                     which throws a RestClientResponseException subclass
     */
    public static RestClient buildRestClient(RestClient.ResponseSpec.ErrorHandler errorHandler,
                                             String user,
                                             String password,
                                             String bearerToken) {
        PoolingHttpClientConnectionManager connectionManager = new PoolingHttpClientConnectionManager();
        // Configure connection timeout on the connection manager
        ConnectionConfig connectionConfig = ConnectionConfig.custom()
                .setConnectTimeout(Timeout.ofMilliseconds(10_000))
                .build();
        connectionManager.setDefaultConnectionConfig(connectionConfig);

        // Configure read timeout (socket timeout) on the request config
        RequestConfig requestConfig = RequestConfig.custom()
                .setResponseTimeout(Timeout.ofMilliseconds(15_000))
                .build();

        HttpClientBuilder httpClientBuilder = HttpClientBuilder.create()
                .setConnectionManager(connectionManager)
                .setDefaultRequestConfig(requestConfig)
                .disableCookieManagement();

        CloseableHttpClient httpClient = httpClientBuilder.build();

        HttpComponentsClientHttpRequestFactory requestFactory =
                new HttpComponentsClientHttpRequestFactory(httpClient);

        List<ClientHttpRequestInterceptor> interceptors = new ArrayList<>();
        interceptors.add(new JSONHeaderInterceptor());
        if (StringUtils.hasText(password)) {
            interceptors.add(new BasicAuthenticationInterceptor(user, password));
        } else if (StringUtils.hasText(bearerToken)) {
            interceptors.add(new BearerTokenInterceptor(bearerToken));
        }
        RestClient.Builder builder = RestClient.builder()
                .requestFactory(new BufferingClientHttpRequestFactory(requestFactory))
                .requestInterceptors(list -> list.addAll(interceptors));
        if (errorHandler != null) {
            builder.defaultStatusHandler(HttpStatusCode::isError, errorHandler);
        }
        return builder.build();
    }

}
