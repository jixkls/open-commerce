package org.opencommerce.storage.service;

import java.util.List;

/**
 * Validates and transforms raw uploaded media bytes into one or more storable assets.
 */
interface MediaProcessor {

    List<ProcessedAsset> process(byte[] rawBytes, String originalFilename);
}
