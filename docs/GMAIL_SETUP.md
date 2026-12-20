# Configuracion de Gmail para FinanzasPE

Esta guia prepara Google Cloud para una integracion Android local con Gmail API. No inventes ni pegues credenciales de ejemplo en el proyecto.

## 1. Proyecto de Google Cloud

1. Abre Google Cloud Console.
2. Crea un proyecto nuevo o selecciona uno existente para FinanzasPE.
3. En APIs y servicios, habilita Gmail API.

## 2. Google Auth Platform

1. Abre Google Auth Platform.
2. Completa la informacion de marca que vera el usuario.
3. Configura la audiencia como `External` si usaras una cuenta Gmail personal.
4. Durante desarrollo, manten la app en modo `Testing`.
5. Agrega la cuenta Gmail del desarrollador como usuario de prueba.

## 3. Scope permitido

Agrega unicamente este scope:

```text
https://www.googleapis.com/auth/gmail.readonly
```

No agregues `gmail.modify`, `gmail.send`, `gmail.compose` ni `mail.google.com`.

## 4. Cliente OAuth Android

1. Crea un cliente OAuth de tipo `Android`.
2. Registra como package name tu identificador de aplicación:

```text
El valor de finanzaspe.applicationId en tu local.properties
```

3. Obtiene el SHA-1 de debug con:

```powershell
.\gradlew.bat signingReport
```

4. Copia el SHA-1 del variant/debug correspondiente y registralo en el cliente Android.

El SHA de debug pertenece a la llave local usada para instalar builds de desarrollo. El SHA de release pertenece a la llave con la que se firma la app publicada. Si usas Play App Signing, revisa tambien el SHA-1 de firma de app en Play Console. Cada firma que distribuya la app necesita su cliente Android o huella registrada.

## 5. Secretos

Una aplicacion Android no debe incluir un client secret dentro de la APK. FinanzasPE usa Google Identity Services en el dispositivo y solicita solo tokens de acceso temporales durante una operacion activa. No se almacena access token, refresh token ni server auth code.

## 6. Antes de publicar

Revisa:

- Pantalla de consentimiento y politica de privacidad.
- Scopes solicitados y justificacion de uso.
- Usuarios de prueba o verificacion si sales de Testing.
- SHA-1 de release o Play App Signing.
- Que no existan client secrets, tokens o cuerpos de correo en el repositorio.
- Que las sugerencias requieran confirmacion manual antes de crear movimientos.
