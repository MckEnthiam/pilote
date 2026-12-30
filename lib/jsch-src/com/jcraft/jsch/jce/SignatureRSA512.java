package com.jcraft.jsch.jce;

public class SignatureRSA512 extends SignatureRSA{
  protected String jcaName(){ return "SHA512withRSA"; }
}
