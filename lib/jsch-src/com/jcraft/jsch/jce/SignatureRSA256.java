package com.jcraft.jsch.jce;

public class SignatureRSA256 extends SignatureRSA{
  protected String jcaName(){ return "SHA256withRSA"; }
}
