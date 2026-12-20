# FinanzasPE

App Android para llevar el control de gastos e ingresos de una cuenta de débito en Perú. Lee los correos de consumo del BCP en Gmail y los avisos de Yape, y muestra el balance por semana, por mes y por categoría.

Todo se guarda en el celular. La app no tiene servidor propio.

> Este repositorio es solo el código base. No incluye credenciales, cuentas ni datos personales. Para usarlo, cada persona debe crear su propio proyecto de Google.

## Qué hace

- **Por revisar:** junta lo que llega de Gmail y de Yape para aprobarlo uno por uno o en grupo, con categoría y nota.
- **Repetidos:** une solo los avisos de la misma operación, y se pueden recuperar.
- **Resumen:** saldo estimado, gastos por semana o mes y gastos por categoría.
- **Seguridad:** PIN al abrir la app. Gmail se usa en modo solo lectura y los tokens no se guardan.

## Requisitos

- Android Studio actualizado y JDK 21.
- Celular o emulador con Android 8.0 o superior.
- Para Gmail: una cuenta de Google y un proyecto de Google Cloud propio, sin facturación.

## Configuración

### 1. Identificador de la app

En `local.properties`, que no se sube a GitHub, agrega tu propio identificador:

```properties
finanzaspe.applicationId=com.tunombre.finanzaspe
```

Si no lo agregas, la app usa `com.example.finanzaspe`.

### 2. Gmail (opcional)

Sigue [docs/GMAIL_SETUP.md](docs/GMAIL_SETUP.md). En resumen:

1. Crea un proyecto en Google Cloud **sin facturación**.
2. Activa **Gmail API**.
3. Configura la pantalla de consentimiento como **Externa** y en **Prueba**, y agrégate como usuario de prueba.
4. Agrega solo el permiso `https://www.googleapis.com/auth/gmail.readonly`.
5. Crea un cliente OAuth **Android** con tu identificador y el SHA-1 de tu llave:

```powershell
.\gradlew.bat signingReport
```

No hay que copiar ninguna clave al código.

### 3. Avisos de Yape (opcional)

En la app, ve a **Opciones → Avisos de Yape → Activar** y da el permiso de notificaciones.

## Comandos

```powershell
.\gradlew.bat assembleDebug        # crear el APK de prueba
.\gradlew.bat installDebug         # instalar en el celular o emulador conectado
.\gradlew.bat testDebugUnitTest    # pruebas automáticas
.\gradlew.bat lintDebug            # revisión de Android
```

## Ramas y versiones

- `prd`: versión estable.
- `dev`: desarrollo.
- Versiones `MAYOR.MENOR.PARCHE`: cambios grandes, medianos y pequeños.

## Privacidad

No subas al repositorio `local.properties`, llaves de firma, archivos `client_secret*.json` ni capturas o correos con datos reales. El `.gitignore` ya los excluye.
