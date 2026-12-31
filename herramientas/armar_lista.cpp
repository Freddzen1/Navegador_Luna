// Arma una lista del bloqueador en la computadora que compila, con el mismo motor de la app.
// Así el celular, la primera vez que se abre, solo la lee: armarla allá tardaba muchísimo en uno modesto.
//
//   armar_lista lista.txt lista.dat   →  dice cuántas reglas quedaron
#include <cstdio>
#include <vector>
#include "ad_block_client.h"

int main(int cuantos, char **que) {
  if (cuantos != 3) return 2;
  FILE *f = fopen(que[1], "rb");
  if (!f) return 1;
  std::vector<char> texto;
  char trozo[65536];
  for (size_t n; (n = fread(trozo, 1, sizeof trozo, f)) > 0;) texto.insert(texto.end(), trozo, trozo + n);
  fclose(f);
  texto.push_back('\0');

  AdBlockClient c;
  c.parse(texto.data(), true);
  int largo = 0;
  char *datos = c.serialize(&largo, false);
  f = fopen(que[2], "wb");
  if (!f || fwrite(datos, 1, largo, f) != static_cast<size_t>(largo) || fclose(f) != 0) return 1;

  // Lo que se guardó tiene que poder leerse, y decir lo mismo.
  AdBlockClient otra;
  std::vector<char> copia(datos, datos + largo);
  copia.push_back('\0');
  if (!otra.deserialize(copia.data(), largo)) return 3;
  auto suma = [](const AdBlockClient &x) {
    return x.numFilters + x.numCosmeticFilters + x.numHtmlFilters + x.numScriptletFilters + x.numExceptionFilters +
           x.numNoFingerprintFilters + x.numNoFingerprintExceptionFilters + x.numNoFingerprintDomainOnlyFilters +
           x.numNoFingerprintAntiDomainOnlyFilters + x.numNoFingerprintDomainOnlyExceptionFilters +
           x.numNoFingerprintAntiDomainOnlyExceptionFilters + x.numHostAnchoredFilters + x.numHostAnchoredExceptionFilters;
  };
  if (suma(c) != suma(otra)) return 4;
  printf("%d\n", suma(c));
  fflush(stdout);
  _Exit(0);
}
