"""Faux relais facon localhost.run qui ne confirme jamais les demandes de session. Usage: relais_muet.py PORT PORT_PUBLIC"""
import paramiko, socket, sys, threading, time
from paramiko.common import MSG_CHANNEL_SUCCESS, MSG_CHANNEL_FAILURE, cMSG_CHANNEL_SUCCESS, cMSG_CHANNEL_FAILURE
MUETS = (cMSG_CHANNEL_SUCCESS, cMSG_CHANNEL_FAILURE, b"\x52")  # et les reponses aux keepalive (REQUEST_FAILURE)
for nom in ('_send_user_message', '_send_message'):
    def muet(self, m, envoi=getattr(paramiko.Transport, nom)):
        if m.asbytes()[:1] not in MUETS: envoi(self, m)
    setattr(paramiko.Transport, nom, muet)
cle = paramiko.RSAKey.generate(2048)
MODE = sys.argv[3] if len(sys.argv) > 3 else 'texte'
class S(paramiko.ServerInterface):
    def __init__(s, t): s.t = t
    def get_allowed_auths(s, u): return 'none,password'
    def check_auth_none(s, u): return paramiko.AUTH_SUCCESSFUL
    def check_auth_password(s, u, p): return paramiko.AUTH_SUCCESSFUL
    def check_channel_request(s, k, i): return paramiko.OPEN_SUCCEEDED
    def check_channel_pty_request(s, *a): return True
    def dire(s, c, txt): threading.Thread(target=lambda: (time.sleep(.5), c.send(txt)), daemon=True).start()
    def check_channel_shell_request(s, c):
        if MODE == 'texte': s.dire(c, 'https://admin.localhost.run/\r\n3f9a-c1b.app.lhr.life tunneled with tls termination, https://3f9a-c1b.app.lhr.life\r\n')
        return True
    def check_channel_exec_request(s, c, cmd): s.dire(c, '{"event":"tcpip-forward","address":"3f9a-c1b.app.lhr.life"}\n'); return True
    def check_port_forward_request(s, a, p):
        def pub():
            l = socket.socket(); l.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1); l.bind(('127.0.0.1', int(sys.argv[2]))); l.listen(20)
            l.settimeout(1)
            while s.t.is_active():
                try: x, o = l.accept()
                except socket.timeout: continue
                x.setblocking(True)
                c = s.t.open_forwarded_tcpip_channel(o, ('3f9a-c1b.app.lhr.life', 80))
                def pompe(r, w, fin):
                    while True:
                        d = r.recv(32768)
                        if not d: break
                        w.sendall(d)
                    fin()
                threading.Thread(target=pompe, args=(x, c, lambda: None), daemon=True).start()
                threading.Thread(target=pompe, args=(c, x, x.close), daemon=True).start()
            l.close()
        threading.Thread(target=pub, daemon=True).start(); return p
l = socket.socket(); l.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1); l.bind(('127.0.0.1', int(sys.argv[1]))); l.listen(5)
gardes = []
while True:
    x, _ = l.accept(); t = paramiko.Transport(x); t.add_server_key(cle); gardes.append(t)
    try: t.start_server(server=S(t))
    except Exception as e: print(e)
