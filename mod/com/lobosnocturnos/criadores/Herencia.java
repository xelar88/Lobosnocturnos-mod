package com.lobosnocturnos.criadores;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.class_2477;
import net.minecraft.class_2561;

/**
 * Herencia de IVs en la crianza (por defecto la estándar de gen 6+, ajustable en Config):
 *  - Se heredan k IVs de los padres: herenciaBase sin objeto, herenciaLazo si alguno lleva Lazo destino.
 *    Las stats heredadas se eligen al azar sin repetir y cada una viene de un padre al azar (1/2).
 *  - Un objeto recio fija UNA de las heredadas: esa stat viene seguro del padre que lo lleva. Si los dos
 *    llevan objeto recio, se aplica uno de los dos al azar (1/2).
 *  - Lo que no se hereda sale al azar: 31 con probabilidad 1/azar31.
 *  - Piedra eterna: la cría saca la naturaleza del padre que la lleva (si la llevan los dos, de uno al azar).
 *
 * P(la cría tiene 31 en todas las stats de G) = media, sobre los casos de objeto recio y sobre todos los
 * subconjuntos S de stats heredadas (equiprobables), de  Π_{t∈G} q(t), con
 *   q(t) = [el que lleva el objeto recio tiene 31 en t]   si t es la stat fijada,
 *   q(t) = (a_t + b_t) / 2                                  si t ∈ S (a_t, b_t = 1 si ese padre tiene 31),
 *   q(t) = 1 / azar31                                        si t no se hereda.
 */
final class Herencia {
   enum Objeto {
      NADA(null, "nada", -1),
      LAZO("destiny_knot", "Lazo destino", -1),
      PS("power_weight", "Pesa recia", 0),
      ATA("power_bracer", "Brazal recio", 1),
      DEF("power_belt", "Cinto recio", 2),
      ATE("power_lens", "Lente recia", 3),
      DFE("power_band", "Banda recia", 4),
      VEL("power_anklet", "Franja recia", 5),
      ETERNA("everstone", "Piedra eterna", -1);

      final String id;
      final String respaldo;
      final int stat;

      Objeto(String id, String respaldo, int stat) {
         this.id = id;
         this.respaldo = respaldo;
         this.stat = stat;
      }

      static Objeto recio(int stat) {
         return values()[2 + stat];
      }

      /** Nombre del juego (clave item.cobblemon.<id>) y, en los recios, la stat que fija. */
      String nombre() {
         if (id == null) {
            return "nada";
         }
         String n = respaldo;
         try {
            String clave = "item.cobblemon." + id;
            if (class_2477.method_10517().method_4678(clave)) {
               n = class_2561.method_43471(clave).getString();
            }
         } catch (Throwable ignored) {
         }
         return stat >= 0 ? n + " (" + Criterio.STAT_CORTO[stat] + ")" : n;
      }
   }

   /** Mejor pareja de objetos para un cruce y la probabilidad que da. */
   record Eleccion(Objeto a, Objeto b, double p) {
   }

   private Herencia() {
   }

   private static int bit(int m, int i) {
      return (m >> i) & 1;
   }

   /** P(31 en todas las stats de g) con esos objetos. a, b = máscaras de 31 de los padres. */
   static double prob31(int a, int b, Objeto oa, Objeto ob, int g) {
      Config c = Config.actual;
      boolean lazo = oa == Objeto.LAZO || ob == Objeto.LAZO;
      int k = Math.max(0, Math.min(6, lazo ? c.herenciaLazo : c.herenciaBase));
      int fa = c.objetosRecios ? oa.stat : -1;
      int fb = c.objetosRecios ? ob.stat : -1;
      double azar = 1.0 / c.azar31;
      if (fa >= 0 && fb >= 0) {
         return 0.5 * caso(a, b, a, fa, k, g, azar) + 0.5 * caso(a, b, b, fb, k, g, azar);
      }
      if (fa >= 0) {
         return caso(a, b, a, fa, k, g, azar);
      }
      if (fb >= 0) {
         return caso(a, b, b, fb, k, g, azar);
      }
      return caso(a, b, 0, -1, k, g, azar);
   }

   /** Media sobre los subconjuntos heredados; fijada = stat del objeto recio (o -1), de "portador". */
   private static double caso(int a, int b, int portador, int fijada, int k, int g, double azar) {
      int libres = fijada >= 0 ? 63 & ~(1 << fijada) : 63;
      int elegir = fijada >= 0 ? Math.max(0, k - 1) : k;
      if (k == 0) {
         fijada = -1;
         libres = 63;
         elegir = 0;
      }
      double suma = 0;
      int n = 0;
      for (int s = 0; s < 64; s++) {
         if ((s & ~libres) != 0 || Integer.bitCount(s) != elegir) {
            continue;
         }
         double p = 1;
         for (int t = 0; t < 6 && p > 0; t++) {
            if (bit(g, t) == 0) {
               continue;
            }
            if (t == fijada) {
               p *= bit(portador, t);
            } else if (bit(s, t) == 1) {
               p *= (bit(a, t) + bit(b, t)) / 2.0;
            } else {
               p *= azar;
            }
         }
         suma += p;
         n++;
      }
      return n == 0 ? 0 : suma / n;
   }

   /**
    * Mejores objetos para que la cría salga con 31 en g.
    * @param modoNat 0 = la naturaleza da igual; 1 = la cría DEBE salir seguro con la naturaleza deseada (para
    *                arrastrarla al siguiente cruce: Piedra eterna en el padre que la tiene); 2 = cruce final:
    *                se multiplica por P(naturaleza deseada) (1 con Piedra eterna en el que la tiene, 1/25 si no).
    * @return null si con modoNat 1 no se puede asegurar la naturaleza.
    */
   static Eleccion mejor(int a, int b, boolean natA, boolean natB, int g, int modoNat) {
      List<Objeto> oa = opciones(a, b, g, natA, modoNat);
      List<Objeto> ob = opciones(b, a, g, natB, modoNat);
      Eleccion mejor = null;
      for (Objeto x : oa) {
         for (Objeto y : ob) {
            if (x == Objeto.LAZO && y == Objeto.LAZO) {
               continue; // con uno basta: el otro lleva algo útil
            }
            double fn = 1;
            if (modoNat > 0) {
               fn = factorNaturaleza(x, y, natA, natB);
               if (modoNat == 1 && fn < 1) {
                  continue;
               }
            }
            double p = prob31(a, b, x, y, g) * fn;
            if (mejor == null || p > mejor.p + 1e-12 || (Math.abs(p - mejor.p) <= 1e-12 && sencillez(x, y) < sencillez(mejor.a, mejor.b))) {
               mejor = new Eleccion(x, y, p);
            }
         }
      }
      return mejor;
   }

   /** Ante empate, los objetos más fáciles de tener: nada < Lazo < recio < eterna. */
   private static int sencillez(Objeto x, Objeto y) {
      return peso(x) + peso(y);
   }

   private static int peso(Objeto o) {
      return o == Objeto.NADA ? 0 : o == Objeto.LAZO ? 1 : o == Objeto.ETERNA ? 3 : 2;
   }

   static double factorNaturaleza(Objeto x, Objeto y, boolean natA, boolean natB) {
      if (!Config.actual.eternaNaturaleza) {
         return 1.0 / 25;
      }
      boolean ea = x == Objeto.ETERNA;
      boolean eb = y == Objeto.ETERNA;
      if (ea && eb) {
         return ((natA ? 1 : 0) + (natB ? 1 : 0)) / 2.0 + ((natA ? 0 : 1) + (natB ? 0 : 1)) / 2.0 / 25;
      }
      if (ea) {
         return natA ? 1 : 1.0 / 25;
      }
      if (eb) {
         return natB ? 1 : 1.0 / 25;
      }
      return 1.0 / 25;
   }

   /** Objetos que tiene sentido darle a un padre: nada, Lazo, el recio de una stat de g que solo tiene él, Piedra eterna. */
   private static List<Objeto> opciones(int yo, int otro, int g, boolean nat, int modoNat) {
      List<Objeto> l = new ArrayList<>();
      l.add(Objeto.NADA);
      l.add(Objeto.LAZO);
      if (Config.actual.objetosRecios) {
         for (int t = 0; t < 6; t++) {
            if (bit(g, t) == 1 && bit(yo, t) == 1 && bit(otro, t) == 0) {
               l.add(Objeto.recio(t));
            }
         }
      }
      if (modoNat > 0 && nat && Config.actual.eternaNaturaleza) {
         l.add(Objeto.ETERNA);
      }
      return l;
   }

   static String porcentaje(double p) {
      if (p >= 0.9995) {
         return "100 %";
      }
      if (p >= 0.1) {
         return String.format(java.util.Locale.ROOT, "%.0f %%", p * 100).replace('.', ',');
      }
      if (p >= 0.001) {
         return String.format(java.util.Locale.ROOT, "%.1f %%", p * 100).replace('.', ',');
      }
      if (p <= 0) {
         return "0 %";
      }
      return "1 entre " + Math.round(1 / p);
   }

   static String stats(int m) {
      if (m == 0) {
         return "ninguna";
      }
      if (m == 63) {
         return "las 6";
      }
      StringBuilder sb = new StringBuilder();
      for (int i = 0; i < 6; i++) {
         if (bit(m, i) == 1) {
            sb.append(sb.length() > 0 ? " " : "").append(Criterio.STAT_CORTO[i]);
         }
      }
      return sb.toString();
   }
}
