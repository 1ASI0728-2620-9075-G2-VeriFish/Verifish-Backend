// SPDX-License-Identifier: MIT
pragma solidity ^0.8.20;

/// @title TraceabilityRegistry
/// @notice Public registry of SHA-256 fingerprints of YakuTrace certificates.
///         Only fingerprints are stored; the data of the certificate stays off-chain.
contract TraceabilityRegistry {
    address public owner;
    mapping(bytes32 => uint256) private anchoredAt;

    event Anchored(bytes32 indexed fingerprint, uint256 timestamp);
    event OwnershipTransferred(address indexed previousOwner, address indexed newOwner);

    error NotOwner();
    error EmptyFingerprint();
    error AlreadyAnchored();
    error InvalidOwner();

    modifier onlyOwner() {
        if (msg.sender != owner) revert NotOwner();
        _;
    }

    constructor() {
        owner = msg.sender;
        emit OwnershipTransferred(address(0), msg.sender);
    }

    /// @notice Records a fingerprint. A fingerprint can be recorded only once.
    function anchor(bytes32 fingerprint) external onlyOwner {
        if (fingerprint == bytes32(0)) revert EmptyFingerprint();
        if (anchoredAt[fingerprint] != 0) revert AlreadyAnchored();
        anchoredAt[fingerprint] = block.timestamp;
        emit Anchored(fingerprint, block.timestamp);
    }

    /// @notice True when the fingerprint was recorded.
    function isAnchored(bytes32 fingerprint) external view returns (bool) {
        return anchoredAt[fingerprint] != 0;
    }

    /// @notice Timestamp (seconds) in which the fingerprint was recorded, or 0.
    function anchoredAtOf(bytes32 fingerprint) external view returns (uint256) {
        return anchoredAt[fingerprint];
    }

    function transferOwnership(address newOwner) external onlyOwner {
        if (newOwner == address(0)) revert InvalidOwner();
        emit OwnershipTransferred(owner, newOwner);
        owner = newOwner;
    }
}
