BIOHEALTHY
Guía para instalar, configurar y usar el sistema

Este sistema web administra el acceso de las personas que trabajan en
BioHealthy. Actualmente incluye una pantalla de inicio de sesión, una
verificación en dos pasos y un panel básico. También guarda un registro de
auditoría y las cuentas en una base de datos SQLite.


Cómo funciona

Se utiliza una sola computadora como servidor. En ella están el programa y la
base de datos:

    data\biohealthy.db

Las demás personas no necesitan instalar el sistema en sus computadoras.
Solo deben abrir el navegador e ingresar a:

    http://localhost:8080

si usan el servidor directamente, o a:

    https://sistema.tudominio.com

cuando el sistema ya está publicado con un dominio.

El servidor debe permanecer encendido y conectado a internet. Si se apaga o
se cierra el programa, nadie podrá entrar al sistema.


Para iniciar sesión

Cada persona debe pasar por tres verificaciones:

1. Usuario o correo y contraseña.
2. Verificación de Cloudflare Turnstile.
3. Código temporal de seis dígitos generado por Google Authenticator.

El código cambia cada 30 segundos. La primera vez que una persona inicia
sesión, el sistema muestra un código QR para configurarlo en el teléfono.


Requisitos para probarlo localmente

Debe tener instalado:

- Java 25.
- Maven.
- PowerShell.


Generar la clave de cifrado

Primero se genera la clave que protege los secretos de los autenticadores:

    mvn -q "-Dexec.mainClass=biohealthy.tools.GenerateKey" exec:java

El resultado debe guardarse en un lugar seguro y configurarse como variable
de entorno:

    [System.Environment]::SetEnvironmentVariable(
        "BIOHEALTHY_TOTP_KEY",
        "LA_CLAVE_GENERADA",
        "User"
    )


Configurar Cloudflare Turnstile para pruebas

Para probar el sistema sin activar un widget real, se pueden usar las claves
oficiales de prueba:

    $env:TURNSTILE_SITE_KEY = "1x00000000000000000000AA"
    $env:TURNSTILE_SECRET_KEY = "1x0000000000000000000000000000000AA"
    $env:TURNSTILE_ALLOWED_HOSTNAMES = "localhost,127.0.0.1"
    $env:SESSION_COOKIE_SECURE = "false"
    $env:FORWARD_HEADERS_STRATEGY = "none"

Para cargar en la sesión actual la clave guardada:

    $env:BIOHEALTHY_TOTP_KEY =
        [Environment]::GetEnvironmentVariable("BIOHEALTHY_TOTP_KEY","User")

Las claves de prueba siempre pasan. Al publicar el sistema, deben reemplazarse
por las claves reales de la cuenta de Cloudflare.


Crear una cuenta

Se ejecuta la herramienta desde una terminal real, no desde una consola
integrada que oculte la escritura de la contraseña:

    mvn -q "-Dexec.mainClass=biohealthy.tools.CreateUser" exec:java

Se deben proporcionar:

- Nombre de usuario.
- Correo electrónico.
- Tipo de cuenta: ADMIN, MEDICO o RECEPCION.
- Contraseña de 8 a 16 caracteres, con una mayúscula, un número y un carácter
  especial.

La primera vez que la persona inicia sesión, el sistema muestra el código QR
para Google Authenticator.


Iniciar el sistema

En Visual Studio Code puede ejecutarse la tarea:

    BioHealthy: ejecutar login (Maven)

También puede iniciarse directamente desde PowerShell:

    mvn spring-boot:run

Después se abre:

    http://localhost:8080

Para ejecutar las pruebas:

    mvn test


Variables de configuración

BIOHEALTHY_TOTP_KEY

Clave usada para cifrar los secretos de los autenticadores. Se genera una sola
vez y debe conservarse aparte de la base de datos.

TOTP_CLOCK_OFFSET_MILLIS

Compensación temporal aplicada únicamente a la validación TOTP. Por defecto es
0. Mantén sincronizado el reloj del servidor y no uses esta compensación como
solución permanente. La tarea local de VS Code la configura en 3600000 (una
hora) para este equipo; elimínala cuando se corrija el reloj de Windows.

TURNSTILE_SITE_KEY

Clave pública del widget de Cloudflare.

TURNSTILE_SECRET_KEY

Clave privada que solo se usa en el servidor.

TURNSTILE_ALLOWED_HOSTNAMES

Dominios desde los cuales se acepta el inicio de sesión. Se deben separar por
comas. Para pruebas locales puede usarse:

    localhost,127.0.0.1

SESSION_COOKIE_SECURE

Debe quedar en false mientras se prueba con HTTP en localhost. Cuando se
publique el sistema con HTTPS, debe cambiarse a true.

FORWARD_HEADERS_STRATEGY

Debe quedar en none para pruebas locales. Cuando se use un túnel o proxy como
Cloudflare, debe cambiarse a native para reconocer HTTPS y la dirección real
de quien inicia sesión.


Publicar el sistema con un dominio

Se utiliza una sola computadora como servidor y se publica el sistema con
Cloudflare Tunnel. Las demás personas solo deben abrir el enlace; no necesitan
instalar nada.

Antes de comenzar se necesita:

- Un dominio propio.
- Una cuenta gratuita de Cloudflare.
- El dominio agregado a esa cuenta.
- La computadora servidor encendida y con internet.
- El sistema configurado para usar el puerto 8080.

Pasos en Cloudflare:

1. Entrar a https://dash.cloudflare.com.
2. Ir a Networking > Tunnels. En cuentas antiguas puede aparecer dentro de
   Zero Trust > Networks > Tunnels.
3. Crear un túnel y ponerle el nombre "biohealthy".
4. Copiar el comando de instalación que Cloudflare muestra para Windows y
   ejecutarlo en PowerShell en el servidor. Así se instala cloudflared y se
   configura el túnel para iniciarse con Windows.
5. En Public Hostname agregar esta ruta:

       Hostname: sistema.tudominio.com
       Service:  HTTP
       URL:      localhost:8080

6. En Turnstile crear o configurar el widget y agregar el mismo hostname:
   sistema.tudominio.com.
7. Configurar estas variables en el servidor:

       TURNSTILE_ALLOWED_HOSTNAMES = sistema.tudominio.com
       SESSION_COOKIE_SECURE       = true
       FORWARD_HEADERS_STRATEGY    = native

8. Usar las claves reales de Turnstile en TURNSTILE_SITE_KEY y
   TURNSTILE_SECRET_KEY.
9. Cerrar y volver a abrir PowerShell para cargar las nuevas variables.
10. Iniciar el sistema y probar https://sistema.tudominio.com desde una
    computadora diferente.

Cloudflare puede cambiar los nombres de sus menús con las actualizaciones.
Si no se encuentra una sección, debe buscarse "Cloudflare Tunnel" en su
documentación.


Reiniciar el autenticador de una persona

Si una persona pierde el teléfono o ya no puede usar la aplicación, se debe
ejecutar:

    mvn -q "-Dexec.mainClass=biohealthy.tools.ResetTotp" exec:java

Después se escribe su usuario o correo. En su próximo inicio de sesión se
mostrará un código QR nuevo y Google Authenticator podrá configurarse de nuevo.


Respaldos

Se debe hacer una copia de seguridad de la carpeta data con frecuencia. La
información principal está en:

    data\biohealthy.db

También debe guardarse una copia de BIOHEALTHY_TOTP_KEY fuera de la
computadora servidor. Sin esa clave no podrán recuperarse correctamente los
secretos del autenticador.

Antes de actualizar el sistema con archivos nuevos, se debe respaldar la base
de datos y la clave. Luego se reemplazan los archivos del programa sin borrar
la carpeta data ni el archivo biohealthy.db.


Reglas de seguridad

- Nunca compartir BIOHEALTHY_TOTP_KEY ni TURNSTILE_SECRET_KEY.
- Nunca escribir esas claves dentro del código ni subirlas a Git.
- Mantener las cuentas de administrador para personas responsables.
- Probar los cambios con cuentas sin privilegios antes de publicar.
- Respaldar data\biohealthy.db y la clave de cifrado por separado.
- Mantener el servidor actualizado y apagarlo solo cuando nadie tenga una
  sesión activa.
