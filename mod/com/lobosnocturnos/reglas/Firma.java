package com.lobosnocturnos.reglas;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * Firma Ed25519 de los documentos que llegan del worker (o de la caché). La firma va sobre los bytes UTF-8 exactos del
 * campo «cuerpo». En el jar solo va la clave PÚBLICA; la privada vive en el PC de Rosado
 * (%USERPROFILE%/.lobos/reglas-ed25519.pem) y nunca sale de ahí.
 *
 * Clave creada el 26-nov-2026 (herramientas/reglas.py firma con la privada). La misma va en REGLAS_PUBLICA del worker.
 */
public final class Firma {
   /** Clave pública Ed25519, 32 bytes en base64 (la misma que REGLAS_PUBLICA en el worker). */
   public static final String PUBLICA = "Rrk9pNXmPcEpgHzLJ9hyIa9spuMDnSPS3TnMq7m0QSo=";
   /** Cabecera DER de una clave pública Ed25519 (SubjectPublicKeyInfo) antes de los 32 bytes. */
   private static final byte[] DER = {0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x03, 0x21, 0x00};

   private Firma() {
   }

   /** true si la firma (base64) es de la clave del jar sobre cuerpo. */
   public static boolean valida(String cuerpo, String firma) {
      return valida(PUBLICA, cuerpo, firma);
   }

   /** Igual, con otra clave pública (las pruebas). Nunca lanza: cualquier fallo es «no vale». */
   public static boolean valida(String publicaB64, String cuerpo, String firma) {
      if (publicaB64 == null || publicaB64.isEmpty() || cuerpo == null || firma == null) {
         return false;
      }
      try {
         byte[] raw = Base64.getDecoder().decode(publicaB64.trim());
         byte[] f = Base64.getDecoder().decode(firma.trim());
         if (raw.length != 32 || f.length != 64) {
            return false;
         }
         byte[] der = new byte[DER.length + 32];
         System.arraycopy(DER, 0, der, 0, DER.length);
         System.arraycopy(raw, 0, der, DER.length, 32);
         PublicKey k = KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(der));
         Signature s = Signature.getInstance("Ed25519");
         s.initVerify(k);
         s.update(cuerpo.getBytes(StandardCharsets.UTF_8));
         return s.verify(f);
      } catch (Exception e) {
         return false;
      }
   }
}
