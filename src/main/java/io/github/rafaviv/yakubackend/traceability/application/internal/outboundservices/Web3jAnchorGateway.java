package io.github.rafaviv.yakubackend.traceability.application.internal.outboundservices;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.web3j.abi.FunctionEncoder;
import org.web3j.abi.FunctionReturnDecoder;
import org.web3j.abi.TypeReference;
import org.web3j.abi.datatypes.Bool;
import org.web3j.abi.datatypes.Function;
import org.web3j.abi.datatypes.Type;
import org.web3j.abi.datatypes.generated.Bytes32;
import org.web3j.crypto.Credentials;
import org.web3j.crypto.RawTransaction;
import org.web3j.crypto.TransactionEncoder;
import org.web3j.protocol.Web3j;
import org.web3j.protocol.core.DefaultBlockParameterName;
import org.web3j.protocol.core.methods.request.Transaction;
import org.web3j.protocol.core.methods.response.EthCall;
import org.web3j.protocol.core.methods.response.EthSendTransaction;
import org.web3j.protocol.core.methods.response.TransactionReceipt;
import org.web3j.protocol.http.HttpService;
import org.web3j.utils.Convert;
import org.web3j.utils.Numeric;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * Talks to the TraceabilityRegistry contract. It is created only when trace.blockchain.enabled is true, and then
 * the contract address and the signing key must be configured (environment variables, never in the repository).
 */
@Component
@ConditionalOnProperty(name = "trace.blockchain.enabled", havingValue = "true")
public class Web3jAnchorGateway implements AnchorGateway {

    private static final BigInteger GAS_LIMIT = BigInteger.valueOf(120_000);
    private static final int RECEIPT_ATTEMPTS = 30;
    private static final long RECEIPT_WAIT_MS = 3_000;

    private final Web3j web3j;
    private final Credentials credentials;
    private final String contractAddress;
    private final String network;
    private final long chainId;
    private final BigInteger priorityFee;

    public Web3jAnchorGateway(@Value("${trace.blockchain.rpc-url}") String rpcUrl,
                              @Value("${trace.blockchain.chain-id}") long chainId,
                              @Value("${trace.blockchain.contract-address:}") String contractAddress,
                              @Value("${trace.blockchain.signer-key:}") String signerKey,
                              @Value("${trace.blockchain.network}") String network,
                              @Value("${trace.blockchain.priority-fee-gwei:35}") long priorityFeeGwei) {
        if (contractAddress == null || contractAddress.isBlank() || signerKey == null || signerKey.isBlank()) {
            throw new IllegalStateException(
                    "trace.blockchain.enabled needs TRACE_CONTRACT_ADDRESS and TRACE_SIGNER_KEY to be set");
        }
        this.web3j = Web3j.build(new HttpService(rpcUrl));
        this.credentials = Credentials.create(signerKey.trim());
        this.contractAddress = contractAddress.trim();
        this.network = network;
        this.chainId = chainId;
        this.priorityFee = Convert.toWei(BigDecimal.valueOf(priorityFeeGwei), Convert.Unit.GWEI).toBigInteger();
    }

    @Override
    public String network() {
        return network;
    }

    @Override
    public String contractAddress() {
        return contractAddress;
    }

    @Override
    public boolean isAnchored(String fingerprintHex) {
        Function function = new Function("isAnchored", List.<Type>of(fingerprint(fingerprintHex)),
                List.<TypeReference<?>>of(new TypeReference<Bool>() {
                }));
        try {
            EthCall call = web3j.ethCall(Transaction.createEthCallTransaction(credentials.getAddress(),
                    contractAddress, FunctionEncoder.encode(function)), DefaultBlockParameterName.LATEST).send();
            if (call.hasError()) {
                throw new IllegalStateException("RPC error: " + call.getError().getMessage());
            }
            List<Type> output = FunctionReturnDecoder.decode(call.getValue(), function.getOutputParameters());
            return !output.isEmpty() && Boolean.TRUE.equals(output.get(0).getValue());
        } catch (IOException e) {
            throw new IllegalStateException("The blockchain node could not be reached", e);
        }
    }

    @Override
    public Receipt anchor(String fingerprintHex) {
        Function function = new Function("anchor", List.<Type>of(fingerprint(fingerprintHex)),
                Collections.emptyList());
        try {
            BigInteger nonce = web3j.ethGetTransactionCount(credentials.getAddress(),
                    DefaultBlockParameterName.PENDING).send().getTransactionCount();
            BigInteger gasPrice = web3j.ethGasPrice().send().getGasPrice();
            BigInteger maxFee = gasPrice.multiply(BigInteger.TWO).max(priorityFee.multiply(BigInteger.valueOf(3)));

            RawTransaction transaction = RawTransaction.createTransaction(chainId, nonce, GAS_LIMIT,
                    contractAddress, BigInteger.ZERO, FunctionEncoder.encode(function), priorityFee, maxFee);
            byte[] signed = TransactionEncoder.signMessage(transaction, chainId, credentials);
            EthSendTransaction sent = web3j.ethSendRawTransaction(Numeric.toHexString(signed)).send();
            if (sent.hasError()) {
                throw new IllegalStateException("RPC error: " + sent.getError().getMessage());
            }
            return waitForReceipt(sent.getTransactionHash());
        } catch (IOException e) {
            throw new IllegalStateException("The blockchain node could not be reached", e);
        }
    }

    private Receipt waitForReceipt(String txHash) throws IOException {
        for (int attempt = 0; attempt < RECEIPT_ATTEMPTS; attempt++) {
            Optional<TransactionReceipt> receipt = web3j.ethGetTransactionReceipt(txHash).send()
                    .getTransactionReceipt();
            if (receipt.isPresent()) {
                if (!"0x1".equals(receipt.get().getStatus())) {
                    throw new IllegalStateException("The transaction " + txHash + " was reverted");
                }
                return new Receipt(txHash, receipt.get().getBlockNumber().longValue());
            }
            try {
                Thread.sleep(RECEIPT_WAIT_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for " + txHash, e);
            }
        }
        throw new IllegalStateException("Timeout waiting for the confirmation of " + txHash);
    }

    private static Bytes32 fingerprint(String hex) {
        byte[] bytes = Numeric.hexStringToByteArray(hex);
        if (bytes.length != 32) {
            throw new IllegalArgumentException("The fingerprint must have 32 bytes");
        }
        return new Bytes32(bytes);
    }
}
