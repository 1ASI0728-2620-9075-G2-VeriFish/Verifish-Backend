const fs = require('fs'), path = require('path'), solc = require('solc');
const source = fs.readFileSync(path.join(__dirname, 'TraceabilityRegistry.sol'), 'utf8');
const out = JSON.parse(solc.compile(JSON.stringify({
  language: 'Solidity',
  sources: { 'TraceabilityRegistry.sol': { content: source } },
  settings: { optimizer: { enabled: true, runs: 200 }, outputSelection: { '*': { '*': ['abi', 'evm.bytecode.object'] } } }
})));
const errors = (out.errors || []).filter(e => e.severity === 'error');
if (errors.length) { console.error(errors.map(e => e.formattedMessage).join('\n')); process.exit(1); }
const c = out.contracts['TraceabilityRegistry.sol'].TraceabilityRegistry;
fs.mkdirSync(path.join(__dirname, 'build'), { recursive: true });
fs.writeFileSync(path.join(__dirname, 'build', 'TraceabilityRegistry.abi.json'), JSON.stringify(c.abi, null, 2));
fs.writeFileSync(path.join(__dirname, 'build', 'TraceabilityRegistry.bin'), c.evm.bytecode.object);
console.log('Compiled: ' + c.abi.length + ' ABI entries, ' + c.evm.bytecode.object.length / 2 + ' bytes');
