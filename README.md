# CERIN Móvil

Aplicación Android del **Centro de Emergencias y Respuesta Inmediata (CERIN)**. Permite al personal de las unidades recibir emergencias asignadas desde la aplicación web, consultar sus datos y registrar el avance de la atención mediante Firebase.

Proyecto universitario desarrollado en **Kotlin y Android Views/XML**, con AppCompat y Material Components.

## Funciones

- Inicio de sesión y recuperación de contraseña con Firebase Authentication.
- Perfil con nombre, correo, rol y unidad asignada, además de cierre de sesión.
- Resumen operativo y consulta del historial según el acceso de la cuenta.
- Entrada y salida de servicio de las unidades.
- Envío de ubicación cuando la central solicita unidades del servicio correspondiente.
- Alerta de emergencia con opciones para aceptar o rechazar la asignación pendiente.
- Seguimiento de la atención: aceptada, en camino, en sitio y finalizada.
- Apertura de la ubicación de la emergencia en una aplicación de mapas.
- Registro de cuentas y unidades desde el apartado de administración.

## Requisitos

- Android Studio compatible con Android Gradle Plugin **9.5.2**.
- Android SDK **37** para compilar.
- JDK **25**, según la configuración del daemon de Gradle incluida en el proyecto.
- Dispositivo o emulador con Android **7.0 (API 24)** o posterior.
- Conexión a Internet y acceso al proyecto Firebase utilizado por CERIN.

El repositorio incluye el wrapper de **Gradle 9.6.0**. No es necesario instalar Gradle por separado.

## Ejecutar el proyecto

1. Clonar el repositorio:

   ```bash
   git clone https://github.com/gibran6132/CERIN-Movil.git
   ```

2. Abrir la carpeta `CERIN-Movil` en Android Studio.
3. Obtener del responsable del proyecto Firebase el archivo de configuración de la aplicación Android con paquete `com.example.cerinmovil` y colocarlo en:

   ```text
   app/google-services.json
   ```

4. Instalar el SDK solicitado y sincronizar Gradle. Android Studio configura la ruta del SDK en el archivo local `local.properties`.
5. Seleccionar el módulo `app` y ejecutar en un dispositivo o emulador.
6. Iniciar sesión con una cuenta autorizada de CERIN.

`google-services.json` y `local.properties` están excluidos del repositorio y deben configurarse en cada equipo. Las contraseñas de las cuentas y las claves de firma tampoco se incluyen.

## Firebase y acceso

La aplicación utiliza Firebase Authentication, Cloud Firestore y una integración heredada con Realtime Database. La asignación de emergencias y la atención descritas aquí utilizan **Cloud Firestore**.

Para usar el sistema completo, Android y la web deben apuntar al mismo proyecto Firebase. Se necesita tener habilitado el acceso mediante correo y contraseña, los perfiles y vínculos de las cuentas, y reglas e índices compatibles con las consultas y transacciones de ambas aplicaciones.

Las colecciones principales son:

| Colección | Uso |
| --- | --- |
| `usuarios` | Datos del personal, rol y unidad asignada. |
| `accesos` | Vínculo entre la cuenta autenticada y su perfil. |
| `unidades` | Tipo de servicio, disponibilidad, ubicación y asignación activa. |
| `Ticket` | Datos del reporte de emergencia. |
| `emergencia` | Asignaciones de reportes a unidades y sus estados de atención. |
| `solicitudesUbicacion` | Solicitudes de ubicación por tipo de servicio. |
| `altasUnidades` | Registro del proceso de alta de una unidad. |
| `contadores` | Consecutivos utilizados por el sistema. |

El rol de administrador permite registrar unidades y consultar el historial de central. El rol `unidad` accede a la información de su unidad y a las emergencias que le corresponden. Los permisos también deben aplicarse en las reglas de Firebase.

Las reglas se encuentran en [firebase/firestore.registro-unidades.rules](firebase/firestore.registro-unidades.rules) y los índices en [firestore.indexes.json](firestore.indexes.json). Estos archivos se incluyen como parte del proyecto; clonar el repositorio o ejecutar la app **no los publica automáticamente** en Firebase.

## Ubicación y alertas

1. La unidad abre **Mi unidad → Entrar en servicio** y concede los permisos solicitados de ubicación y notificaciones.
2. La central web guarda un reporte y solicita ubicaciones al tipo de servicio requerido: policía, ambulancia o bomberos.
3. Las unidades disponibles de ese servicio responden con una ubicación reciente y su precisión.
4. La web selecciona y reserva una unidad, y guarda la asignación en Firestore.
5. Android detecta la nueva asignación, muestra una notificación local y abre la atención al seleccionarla. Si la app está visible, también puede mostrar la alerta directamente.
6. La unidad acepta o rechaza. Si acepta, confirma los avances hasta finalizar la atención.

```text
pendiente → aceptada → en_camino → en_sitio → finalizada
pendiente → rechazada
```

La recepción depende de los listeners de Firestore y del servicio en primer plano de Android. Se utilizan **notificaciones locales**, sin Firebase Cloud Messaging (FCM). El servicio debe seguir activo, con conexión y permisos habilitados. La ubicación se captura bajo solicitud; no se publica un recorrido continuo.

En el emulador es necesario establecer una ubicación desde sus controles. Para probar una alerta completa también se necesita la web activa y una emergencia de prueba asignada a la unidad.

La explicación detallada está en [UBICACION_Y_NOTIFICACIONES.md](UBICACION_Y_NOTIFICACIONES.md).

## Estructura

```text
app/src/main/java/com/example/cerinmovil/  Código Kotlin
app/src/main/res/layout/                  Pantallas XML
app/src/main/res/                         Imágenes, iconos, textos y temas
app/src/test/                            Pruebas unitarias
app/src/androidTest/                     Pruebas instrumentadas
app/src/debug/                           Configuración y utilidades de depuración
firebase/                                Reglas de Firestore
```

La actividad de entrada es `InicioSesion`. `Principal` contiene la navegación entre el panel, reportes, perfil y unidad. `ServicioUnidad` atiende las solicitudes de ubicación y avisos de asignación; `AtencionActivity` muestra la emergencia y permite registrar los avances.

## Compilar y ejecutar pruebas

Desde PowerShell, en la raíz del proyecto y con la configuración de Firebase disponible:

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
```

Las pruebas instrumentadas requieren un dispositivo o emulador y, según el caso, cuentas y datos de prueba preparados. No deben ejecutarse con emergencias operativas.

La ejecución habitual usa Firebase real (`firebaseEmuladores=false`). El código también contempla los parámetros Gradle `firebaseEmuladores` y `servidorFirebase` para un entorno de pruebas con emuladores de Firebase; ese entorno debe prepararse por separado.

## Alcance actual

La web realiza la búsqueda y reserva de unidades, por lo que su coordinador debe permanecer abierto para gestionar nuevas asignaciones y reasignaciones. Un reporte guardado sin una unidad asignada todavía no genera una alerta móvil.

Finalizar la atención de una unidad libera su reserva, pero no cierra automáticamente el estado global del reporte: pueden participar otros servicios. La app abre mapas externos; no incluye navegación de rutas dentro de la aplicación. Las funciones de chat y solicitud de apoyo adicional no forman parte del flujo implementado.
