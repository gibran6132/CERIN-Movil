# Cómo comparte ubicación y recibe emergencias CERIN

## 1. La unidad entra en servicio

El personal inicia sesión con su cuenta y abre **Mi unidad → Entrar en servicio**.
La cuenta debe tener un perfil con rol `unidad`, su `unidadID` y el vínculo
`accesos/{UID de Auth}.usuarioID` al documento de `usuarios`.

Android solicita permiso de ubicación y comprueba que el GPS esté encendido.
En Android 13 o posterior también solicita permiso para mostrar notificaciones.
Después cambia la unidad a disponible e inicia `ServicioUnidad`, un servicio de
ubicación en primer plano. La notificación permanente indica que el turno está activo.

Estar disponible no significa que ya se haya enviado una ubicación válida.
El servicio espera la solicitud de la central. En el emulador hace falta establecer
un punto de ubicación desde sus controles; en un teléfono se utiliza la ubicación
que proporcione Android.

Código: app/src/main/java/com/example/cerinmovil/UnidadFragment.kt y ServicioUnidad.kt.

## 2. La web solicita ubicación por servicio

Después de guardar el reporte, la web inicia la búsqueda para los servicios
seleccionados: policía, ambulancia o bomberos. Publica la solicitud en:

```text
solicitudesUbicacion/policia
solicitudesUbicacion/ambulancia
solicitudesUbicacion/bomberos
```

Cada solicitud contiene `solicitudID`, `fecha` y `vigenteHasta`.
Android mantiene un listener de Firestore sobre el documento de su propio tipo de
servicio. Procesa una solicitud nueva, vigente y recibida del servidor si la unidad
está disponible. Una solicitud de ambulancia no activa el GPS de una unidad de policía.

El servicio no publica un recorrido continuo: busca una captura al recibir una
solicitud. Consulta los proveedores GPS y red habilitados, con un máximo de
20 segundos para obtenerla.

## 3. Android publica las coordenadas

Solo acepta una captura con antigüedad de hasta 120 segundos y precisión informada
entre 0 y 100 metros. Tras obtenerla deja de escuchar actualizaciones de ubicación
y actualiza el documento de su unidad:

| Campo | Contenido |
| --- | --- |
| ubicacion | GeoPoint: latitud y longitud |
| fechaCaptura | Momento de la captura del dispositivo |
| fechaUbicacion | Fecha del servidor Firebase al guardar |
| precisionMetros | Precisión reportada por Android |

La escritura se realiza en `unidades/{unidadID}` mediante
`RepositorioAsignaciones.publicarUbicacion`. Las reglas de Firebase deben permitir
a esa cuenta actualizar únicamente la ubicación de su propia unidad y validar
fechas y precisión. Si Firebase rechaza la escritura, la app informa el error;
no muestra que se envió correctamente.

La posición del teléfono y la posición de la emergencia son datos diferentes.
La emergencia conserva sus coordenadas en `Ticket/{ticketID}.ubicacion`.

Código: app/src/main/java/com/example/cerinmovil/RepositorioAsignaciones.kt.

## 4. La web elige y reserva una unidad

La web espera las respuestas y compara la distancia al lugar del reporte.
Selecciona una unidad disponible del servicio requerido, con ubicación reciente
y precisión válida. La distancia geográfica no representa un tiempo de llegada
ni una ruta de tránsito.

La reserva se guarda en una transacción de Firestore que coordina:

- `emergencia/{asignacionID}`: referencia al reporte, unidad, servicio,
  estado pendiente, fechas y vencimiento.
- `unidades/{unidadID}`: estado reservada y asignacionActivaID.
- `Ticket/{ticketID}/unidadesAutorizadas/{unidadID}`: autorización para leer el reporte.
- `Ticket/{ticketID}/despachos/{tipoServicio}`: referencia al despacho del servicio.

Esto evita reservar la misma unidad simultáneamente para dos reportes.
Si no hay una ubicación utilizable o no hay unidades disponibles, el reporte
permanece guardado y la web muestra que falta asignarlo.

El coordinador de la web necesita permanecer ejecutándose en el navegador.
Cerrar la web impide garantizar nuevas búsquedas o reasignaciones automáticas.

Las asignaciones nuevas creadas por la web tienen un ID legible formado por el
reporte, servicio e intento: por ejemplo, emergencia004_policia_001. Una
reasignación avanza a emergencia004_policia_002. El consecutivo se obtiene dentro
de la transacción a partir del despacho anterior; un ID ocupado se rechaza
en lugar de sobrescribirlo. Los documentos antiguos conservan sus referencias.
La cuenta se vincula mediante accesos/acceso_{correo} con usuarioID y el UID de
Authentication; también se admiten vínculos anteriores cuyo ID era el UID.
El UID autentica la cuenta y no equivale al nombre de la unidad ni al folio.

Las reglas permiten consultar un reporte con ACL histórica o, como compatibilidad
con ACL antiguas no migradas, mediante la reserva activa. Esta alternativa exige
que el perfil corresponda a la cuenta, que la unidad esté reservada u ocupada y
que asignacionActivaID apunte a una asignación activa de esa misma unidad y reporte.
No concede acceso a reportes ajenos ni repara el historial de ACL que falten.

## 5. Cómo llega la notificación al teléfono

`ServicioUnidad` también escucha `unidades/{unidadID}`.
Cuando detecta un nuevo `asignacionActivaID`, construye una notificación local
de Android con el título **Nueva emergencia asignada**.

Utiliza el canal `asignaciones`, de importancia alta. Al tocar la notificación,
un PendingIntent abre `AtencionActivity` con el ID de la asignación. Si CERIN
está visible en `Principal`, su listener también puede abrir la pantalla de
atención al detectar esa asignación.

La app consulta la asignación en `emergencia` y los datos del reporte en
`Ticket`. Si está pendiente, presenta `alerta_emergencia.xml`, con las acciones
para aceptar o rechazar. Después utiliza `actividad_atencion.xml` para mostrar
los datos y avances.

**Esta implementación utiliza listeners de Firestore y notificaciones locales;
no utiliza Firebase Cloud Messaging (FCM).** Para recibir el aviso del sistema
debe estar funcionando el servicio y estar permitido el canal de notificaciones.
Un cierre forzado, la pérdida de conexión o la detención del servicio impiden
garantizar la recepción mientras está detenido. El servicio no se reinicia
automáticamente después de que Android lo termine; hay que revisar y activar
nuevamente el turno.

Negar las notificaciones puede ocultar el aviso del sistema, aunque la asignación
siga existiendo en Firebase y pueda verse dentro de la aplicación.

## 6. Aceptación y cambios de estado

La unidad confirma cada paso:

```text
pendiente → aceptada → en_camino → en_sitio → finalizada
pendiente → rechazada
```

Al aceptar, una transacción comprueba la reserva y el vencimiento, actualiza la
asignación, añade `aceptadaPorUID` y marca la unidad como ocupada.
Al rechazar o finalizar, actualiza la asignación y libera la unidad
en la misma transacción: disponible y asignacionActivaID nulo.

Los cambios se guardan en Firestore y la web los observa. Android no cambia
automáticamente el estado global del Ticket, porque puede haber otros servicios
atendiendo el mismo reporte. Si termina el plazo de aceptación, la web debe
gestionar la cancelación y la siguiente búsqueda.

Código: AtencionActivity.kt, EstadoAtencion.kt y RepositorioAsignaciones.kt.

## Comprobación del recorrido

1. Iniciar sesión con una cuenta de unidad y activar el turno, GPS y permisos.
2. Mantener la web abierta y guardar un reporte con ubicación y servicio requerido.
3. Comprobar que aparecen coordenadas y fechas recientes en su unidad.
4. Comprobar la reserva y asignacionActivaID.
5. Ver la alerta en Android, aceptar y confirmar los avances.
6. Verificar que la web refleja los estados y que la atención aparece en el historial.

Si no llega la alerta, revisar en ese orden: solicitud GPS vigente, publicación de
ubicación, creación de asignación, unidad vinculada, conexión, servicio activo
y permiso de notificaciones. Un reporte guardado sin despacho todavía no genera
una notificación.
