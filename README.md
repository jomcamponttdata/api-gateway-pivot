# api-gateway

Borde de acceso del sistema: enrutamiento reactivo, validacion de JWT con Keycloak y propagacion de X-Customer-Id.

## Stack y persistencia

- **Stack:** Spring Cloud Gateway + Spring Security OAuth2 Resource Server + WebFlux
- **Persistencia:** Sin base de datos propia. Descubre los servicios via Eureka.
- **Puerto:** 8080
- **Contrato OpenAPI:** ver `src/main/resources/openapi/`

## Endpoints principales

- `/api/v1/customers/** -> lb://CUSTOMER-SERVICE`
- `/api/v1/accounts/** -> lb://ACCOUNT-SERVICE`
- `/api/v1/credits/**, /api/v1/credit-cards/** -> lb://CREDIT-SERVICE`
- `/api/v1/movements/** -> lb://TRANSACTION-SERVICE`
- `/api/v1/debit-cards/** -> lb://DEBIT-CARD-SERVICE`
- `/api/v1/yanki/** -> lb://YANKI-SERVICE`
- `/actuator/health -> publico`

## Configuracion

Variables de entorno: `API_GATEWAY_PORT, CONFIG_SERVER_URL, EUREKA_SERVER_URL, KEYCLOAK_ISSUER_URI`.
Los valores por defecto de desarrollo estan en `application.yml`; la configuracion centralizada
en `config-server/src/main/resources/config/` del repositorio de infraestructura.

Reglas: /api/** requiere rol CUSTOMER o ADMIN; POST /api/v1/credits/overdue-scan requiere ADMIN. El header X-Customer-Id se inyecta desde el claim customer_id del JWT.

## Arranque

```powershell
.\mvnw.cmd -B -ntp clean package
.\mvnw.cmd -jar target/api-gateway-0.0.1-SNAPSHOT.jar
```

## Calidad

```powershell
.\mvnw.cmd -B -ntp checkstyle:check
.\mvnw.cmd -B -ntp verify
```

CI/CD: ver `CI-CD.md`. Instrucciones completas de la plataforma: `InstruccionesParteIII.md` en la raiz.
