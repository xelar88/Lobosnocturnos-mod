package com.lobosnocturnos.app;

import java.util.HashMap;
import org.cef.callback.CefCallback;
import org.cef.handler.CefResourceHandlerAdapter;
import org.cef.misc.IntRef;
import org.cef.misc.StringRef;
import org.cef.network.CefRequest;
import org.cef.network.CefResponse;

/**
 * Una petición al origen sellado, contestada por el mod (6.1.0, 3-dic-2026). API de recursos de MCEF 2.1.6:
 * processRequest (se arma la respuesta fuera de CEF y se llama a Continue), getResponseHeaders y readResponse.
 */
final class RespuestaCef extends CefResourceHandlerAdapter {
   private volatile Servidor.Resp resp;
   private volatile boolean cancelada;
   private int pos;

   @Override
   public boolean processRequest(CefRequest req, CefCallback cb) {
      String url = req.getURL();
      String metodo = req.getMethod();
      String rango = req.getHeaderByName("Range");
      Servidor.atender(url, metodo, rango == null || rango.isEmpty() ? null : rango).whenComplete((r, e) -> {
         this.resp = r != null ? r : Servidor.error(500);
         if (!this.cancelada) {
            cb.Continue();
         }
      });
      return true;
   }

   @Override
   public void getResponseHeaders(CefResponse r, IntRef largo, StringRef redireccion) {
      Servidor.Resp x = this.resp != null ? this.resp : Servidor.error(500);
      r.setStatus(x.estado());
      r.setStatusText(texto(x.estado()));
      r.setMimeType(x.mime());
      r.setHeaderMap(new HashMap<>(x.cabeceras()));
      largo.set(x.cuerpo().length);
   }

   @Override
   public boolean readResponse(byte[] fuera, int cuanto, IntRef leidos, CefCallback cb) {
      Servidor.Resp x = this.resp;
      byte[] b = x == null ? new byte[0] : x.cuerpo();
      int quedan = b.length - this.pos;
      if (quedan <= 0) {
         leidos.set(0);
         return false;
      }
      int k = Math.min(cuanto, quedan);
      System.arraycopy(b, this.pos, fuera, 0, k);
      this.pos += k;
      leidos.set(k);
      return true;
   }

   @Override
   public void cancel() {
      this.cancelada = true;
   }

   private static String texto(int estado) {
      return switch (estado) {
         case 200 -> "OK";
         case 206 -> "Partial Content";
         case 404 -> "Not Found";
         case 405 -> "Method Not Allowed";
         default -> "Error";
      };
   }
}
