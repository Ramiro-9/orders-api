# Orders API

> Estado: primera implementación; las 6 pruebas unitarias pasan con Java 21 y Maven 3.9.12. Pendiente validar concurrencia real contra PostgreSQL.

API REST de productos, inventario y pedidos con Java 21 y Spring Boot. Mantiene el precio y nombre del producto en cada pedido y evita confirmar compras por encima del stock disponible.

## Stack

- Java 21, Spring Boot 3.4, Spring Security como OAuth2 Resource Server.
- PostgreSQL y Flyway para persistencia y migraciones.
- RabbitMQ para eventos de pedidos, publicados mediante una tabla outbox transaccional.
- JUnit 5 y Mockito para pruebas unitarias.
- OpenAPI/Swagger UI.
- **Sin Docker ni Testcontainers**: PostgreSQL y RabbitMQ se instalan y ejecutan directamente en la máquina.

## Instalación y ejecución

Requisitos: JDK 21, Maven 3.9 o posterior, PostgreSQL 15 o posterior y RabbitMQ 3.12 o posterior, todos instalados localmente.

1. Crear la base y el usuario en PostgreSQL:

   ```sql
   CREATE USER orders WITH PASSWORD 'orders';
   CREATE DATABASE orders OWNER orders;
   ```

2. Iniciar PostgreSQL y RabbitMQ desde sus instalaciones del sistema. La aplicación declara en RabbitMQ el exchange y la cola `orders.events` al conectar.
3. Configurar la URL de JWKS de Auth API y, si corresponde, su issuer:

   ```sh
   export AUTH_JWKS_URI='http://localhost:8090/.well-known/jwks.json'
   export AUTH_ISSUER_URI='https://auth.example.com' # opcional; debe coincidir con el claim iss
   ```

   Auth API debe publicar una JWKS compatible con firma RSA/RS256. El JWT debe incluir el identificador de usuario en `sub` y un rol en `roles` (lista) o `role`; se aceptan `USER` y `ADMIN` sin distinguir mayúsculas. No se encontró el código de Auth API en este proyecto para verificar su formato real.
4. Desde `orders-api/`, ejecutar:

   ```sh
   mvn test
   mvn spring-boot:run
   ```

Flyway crea el esquema al iniciar. La API queda en `http://localhost:8080`; la documentación OpenAPI está en `/swagger-ui.html`.

### Configuración opcional

| Variable | Valor predeterminado | Uso |
|---|---|---|
| `ORDERS_DATABASE_URL` | `jdbc:postgresql://localhost:5432/orders` | URL PostgreSQL |
| `ORDERS_DATABASE_USER` | `orders` | Usuario PostgreSQL |
| `ORDERS_DATABASE_PASSWORD` | `orders` | Contraseña PostgreSQL |
| `RABBITMQ_HOST` | `localhost` | Host de RabbitMQ |
| `RABBITMQ_PORT` | `5672` | Puerto AMQP |
| `RABBITMQ_USER` / `RABBITMQ_PASSWORD` | `guest` / `guest` | Credenciales RabbitMQ |
| `AUTH_JWKS_URI` | `http://localhost:8090/.well-known/jwks.json` | JWKS de Auth API |
| `AUTH_ISSUER_URI` | vacío | Valida `iss` cuando se define |
| `PORT` | `8080` | Puerto HTTP |

## Endpoints

| Método | Ruta | Acceso |
|---|---|---|
| `GET` | `/products?search=&page=0&size=20` | Público; solo productos activos |
| `GET` | `/products/{id}` | Público; solo productos activos |
| `POST` | `/products` | `ADMIN` |
| `PUT` | `/products/{id}` | `ADMIN` |
| `PATCH` | `/products/{id}/status` | `ADMIN` |
| `POST` | `/products/{id}/stock-movements` | `ADMIN` |
| `GET` | `/products/{id}/stock-movements` | `ADMIN` |
| `POST` | `/orders` | Usuario autenticado; el dueño se obtiene de `sub` |
| `GET` | `/orders?page=0&size=20` | Usuario: propios; `ADMIN`: todos |
| `GET` | `/orders/{id}` | Dueño o `ADMIN` |
| `POST` | `/orders/{id}/confirm` | Dueño |
| `POST` | `/orders/{id}/cancel` | Dueño; pedido `PENDING` o `CONFIRMED` |
| `POST` | `/orders/{id}/ship` | `ADMIN`; pedido confirmado o pagado |
| `POST` | `/orders/{id}/deliver` | `ADMIN`; pedido enviado |

El tamaño de página admite de 1 a 100 elementos. Los errores de dominio usan `application/problem+json`; stock insuficiente y transiciones inválidas responden `409 Conflict`.

## Reglas y concurrencia

- Todas las operaciones que modifican existencias se ejecutan dentro de transacciones PostgreSQL; `stock` tiene además una restricción `CHECK (stock >= 0)`.
- Al confirmar, la transacción bloquea primero la fila del pedido y luego las filas de productos con `SELECT ... FOR UPDATE`, siempre ordenadas por UUID. Valida todas las cantidades antes de descontar ninguna. Si falla cualquier actualización, se revierte toda la transacción, incluidos los movimientos y el estado.
- El bloqueo del pedido serializa confirmaciones repetidas: una segunda confirmación ve el estado confirmado y devuelve el pedido sin volver a descontar. Ordenar las filas bloqueadas reduce el riesgo de deadlocks entre pedidos que comparten productos.
- Se elige bloqueo pesimista por fila en PostgreSQL en lugar de reintentar conflictos optimistas: hace explícita la exclusión mutua sobre el stock y es apropiado para el objetivo de no sobreventa. Las compras concurrentes de un mismo producto se serializan en esa fila.
- Los precios y nombres se copian al crear el pedido. Cancelar un pedido confirmado restaura cada cantidad y genera un movimiento `RETURN`; cancelar uno pendiente no toca el stock.
- Los cambios de estado escriben un evento en `outbox_events` en la misma transacción de negocio. El relay los envía a RabbitMQ con publisher confirms y marca el evento como publicado después del ACK. Ante una caída, queda pendiente para reintento; como puede repetirse si el proceso cae después del ACK y antes del commit, los consumidores deben ser idempotentes.
- Los productos no tienen endpoint de borrado: se desactivan y dejan de aparecer en el catálogo público.

## Alcance actual

`PAID` está contemplado en el modelo, pero no hay endpoint de pagos en este proyecto; un pedido puede enviarse desde `CONFIRMED` o `PAID`. Las 6 pruebas unitarias cubren la captura del precio, la agregación de líneas repetidas, el rechazo sin descuentos parciales y la idempotencia de confirmación; se ejecutaron correctamente con Java 21 y Maven 3.9.12. La prueba de concurrencia real y las transacciones contra PostgreSQL siguen pendientes; se realizarán con PostgreSQL instalado localmente, ya que se descartaron Docker y Testcontainers.