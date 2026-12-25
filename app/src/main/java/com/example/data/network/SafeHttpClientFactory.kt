package com.example.data.network

import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import okhttp3.Dns
import okhttp3.OkHttpClient

/**
 * Custom DNS resolver that rejects any loopback, private, link-local, or multicast IP addresses
 * to ensure network requests only ever connect to public internet hosts.
 */
object PublicOnlyDns : Dns {
  override fun lookup(hostname: String): List<InetAddress> {
    if (UrlValidator.isObviouslyUnsafeHost(hostname)) {
      throw UnknownHostException("Blocked unsafe host: $hostname")
    }
    val addresses = Dns.SYSTEM.lookup(hostname)
    val publicAddresses = addresses.filter { UrlValidator.isPublicAddress(it) }
    if (publicAddresses.isEmpty()) {
      throw UnknownHostException("No public IP addresses allowed for host: $hostname")
    }
    return publicAddresses
  }
}

object SafeHttpClientFactory {
  const val USER_AGENT = "PinSaveAndroid/1.0 (+https://pinsave.local)"

  fun create(): OkHttpClient {
    return OkHttpClient.Builder()
        .dns(PublicOnlyDns)
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
  }
}
