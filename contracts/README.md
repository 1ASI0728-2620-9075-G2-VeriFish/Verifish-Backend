# TraceabilityRegistry (YakuTrace)

Contrato que guarda en la blockchain la **huella SHA-256** de cada certificado de trazabilidad.
Solo se guardan huellas: los datos del certificado se quedan en la base de datos del backend.

| Función | Quién | Qué hace |
|---|---|---|
| `anchor(bytes32)` | solo el dueño | Registra la huella con la hora del bloque. Una huella no se puede registrar dos veces. |
| `isAnchored(bytes32)` | cualquiera | `true` si la huella fue registrada. |
| `anchoredAtOf(bytes32)` | cualquiera | Hora (segundos) del registro, o 0. |
| `transferOwnership(address)` | solo el dueño | Cambia el dueño. |

## Pruebas (no usa red ni dinero)

```powershell
cd contracts
npm install
npm test
```

Compila con `solc` y prueba el contrato en una blockchain local (ganache). Una línea de aviso sobre `µWS`
es normal.

## Publicar en Polygon Amoy (con Remix y MetaMask)

1. Abre https://remix.ethereum.org y crea `TraceabilityRegistry.sol` con el contenido de este archivo.
2. En **Solidity compiler**, versión `0.8.24`, pulsa **Compile**.
3. En **Deploy & run**, entorno **Injected Provider - MetaMask** (MetaMask en la red Polygon Amoy).
4. Pulsa **Deploy** y confirma en MetaMask. Copia la **dirección del contrato** (empieza con `0x`).
5. Comprueba en https://amoy.polygonscan.com/address/<dirección>.

La cuenta que publica el contrato queda como **dueño**: es la única que puede registrar huellas. El backend
firma con esa misma cuenta (variables `TRACE_*`, solo en Azure; nunca en el repositorio).
