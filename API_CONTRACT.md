# Contrato API — App SEÑAL ↔ Backend

La app solo habla con estos endpoints (nunca con Xtream directamente). Todas
las peticiones (salvo `/api/auth/login`) llevan `Authorization: Bearer <JWT>`.
Base URL: `http://185.192.20.245:3000`.

El parseo en `ApiClient.java` es tolerante: acepta varios nombres de campo
alternativos (ver `firstString()`), así que pequeñas diferencias de naming no
rompen la app. Esto documenta la forma esperada por defecto.

## POST /api/auth/login
Body: `{"username":"...","password":"..."}`
Respuesta: `{"token":"<jwt>"}`

## GET /api/catalog/{live|movie|series}
Query: `?page=1&limit=60` y opcionalmente `&category=<id>`
Respuesta (paginada):
```json
{
  "categories": [{"id":"1","name":"Deportes"}],
  "items": [{
    "id":"123","name":"ESPN","logo":"https://...",
    "categoryId":"1","categoryName":"Deportes",
    "number": 101,
    "epgNow": {"title":"Fútbol en vivo","start":"...","end":"..."},
    "epgNext": {"title":"Noticias","start":"...","end":"..."},
    "year":"2024","duration":120,"rating":"8.4",
    "synopsis":"...","genre":"Acción","seasons":3,"episodes":24,
    "added": 1732000000000
  }],
  "total": 5000, "page": 1, "limit": 60
}
```
`categories` solo es obligatorio en la respuesta de la página 1 sin filtro
(la app la cachea y no la vuelve a pedir). La app pagina con `page`/`limit`
haciendo scroll infinito — nunca pide el catálogo completo de una vez.

## GET /api/catalog/series/{id}
Detalle de episodios: `{"episodes":[{"id":"...","season":1,"num":1,"title":"...","duration":42,"synopsis":"..."}]}`

## GET /api/search?q=texto&type=live|movie|series (opcional)
Misma forma de `items` que el catálogo, pero cada item debe incluir
`"type"` o `"kind"` para saber si es canal/película/serie.

## POST /api/playback/{id}
Body: `{"kind":"live|movie|series"}` → resuelve la URL reproducible.
Respuesta: `{"url":"https://.../stream.m3u8"}`

El mismo endpoint se reutiliza para reportar progreso (no hay otro endpoint
de escritura para esto en el contrato original):
Body: `{"kind":"...","position":123456,"duration":789000}`
La app asume que el servidor usa esto para alimentar `/api/history` y
`/api/continue`.

## GET /api/favorites
Devuelve la lista de favoritos con la misma forma de `items` (cada uno con
`kind`/`type`).

## POST /api/favorites
Body: `{"kind":"live|movie|series","id":"...","action":"add|remove"}`

## GET /api/history
Lista de "Recientes" (mismos campos que un item de catálogo).

## GET /api/continue
```json
{"items":[{"kind":"movie","item":{...},"position":123456,"duration":789000}]}
```
(también acepta un array plano en la raíz).

## Notas de seguridad
- La app nunca almacena usuario/contraseña de Xtream — solo el JWT recibido.
- El JWT vencido/ inválido debe responder `401`/`403`; la app fuerza logout
  y vuelve a Login automáticamente.
