const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs'), path = require('path');
const ganache = require('ganache');
const { BrowserProvider, ContractFactory, sha256, toUtf8Bytes, ZeroHash } = require('ethers');

const abi = JSON.parse(fs.readFileSync(path.join(__dirname, '..', 'build', 'TraceabilityRegistry.abi.json'), 'utf8'));
const bin = '0x' + fs.readFileSync(path.join(__dirname, '..', 'build', 'TraceabilityRegistry.bin'), 'utf8');

async function setup() {
  const provider = new BrowserProvider(ganache.provider({ logging: { quiet: true }, chain: { chainId: 1337 } }));
  const owner = await provider.getSigner(0);
  const other = await provider.getSigner(1);
  const registry = await new ContractFactory(abi, bin, owner).deploy();
  await registry.waitForDeployment();
  return { registry, owner, other, provider };
}

// A reverted call may fail when it is sent (gas estimation) or when it is mined, depending on the node.
const reverts = (promise, reason) =>
  assert.rejects(async () => (await promise).wait(), new RegExp(reason + '|revert|CALL_EXCEPTION', 'i'));

const fingerprint = (text) => sha256(toUtf8Bytes(text)); // same as SHA-256 of the certificate JSON

test('the deployer is the owner', async () => {
  const { registry, owner } = await setup();
  assert.equal(await registry.owner(), await owner.getAddress());
});

test('the owner anchors a fingerprint and anyone can read it', async () => {
  const { registry, other } = await setup();
  const f = fingerprint('{"batch":"LOT-1"}');
  assert.equal(await registry.isAnchored(f), false);
  assert.equal(await registry.anchoredAtOf(f), 0n);

  await (await registry.anchor(f)).wait();

  const asReader = registry.connect(other);
  assert.equal(await asReader.isAnchored(f), true);
  assert.ok((await asReader.anchoredAtOf(f)) > 0n);
  assert.equal(await asReader.isAnchored(fingerprint('{"batch":"LOT-2"}')), false);
});

test('anchoring emits the Anchored event with the fingerprint', async () => {
  const { registry } = await setup();
  const f = fingerprint('event');
  const receipt = await (await registry.anchor(f)).wait();
  const event = receipt.logs.map((l) => registry.interface.parseLog(l)).find((l) => l.name === 'Anchored');
  assert.equal(event.args.fingerprint, f);
});

test('a fingerprint cannot be anchored twice', async () => {
  const { registry } = await setup();
  const f = fingerprint('twice');
  await (await registry.anchor(f)).wait();
  await reverts(registry.anchor(f), 'AlreadyAnchored');
});

test('an empty fingerprint is rejected', async () => {
  const { registry } = await setup();
  await reverts(registry.anchor(ZeroHash), 'EmptyFingerprint');
});

test('only the owner can anchor', async () => {
  const { registry, other } = await setup();
  await reverts(registry.connect(other).anchor(fingerprint('x')), 'NotOwner');
});

test('ownership can be transferred, and not to the zero address', async () => {
  const { registry, other } = await setup();
  await reverts(registry.transferOwnership('0x0000000000000000000000000000000000000000'), 'InvalidOwner');
  await (await registry.transferOwnership(await other.getAddress())).wait();
  assert.equal(await registry.owner(), await other.getAddress());
  await (await registry.connect(other).anchor(fingerprint('new owner'))).wait();
  await reverts(registry.anchor(fingerprint('old owner')), 'NotOwner');
});
