import socket, struct, sys, time

def _pack(i, t, body):
    p = struct.pack("<ii", i, t) + body.encode() + b"\0\0"
    return struct.pack("<i", len(p)) + p

def _rx(s, n):
    o = b""
    while len(o) < n:
        c = s.recv(n - len(o))
        if not c: raise EOFError
        o += c
    return o

class Rcon:
    def __init__(self, port=25572, pw="sgtest"):
        self.s = socket.create_connection(("127.0.0.1", port), timeout=30)
        self.s.sendall(_pack(1, 3, pw))
        self._read()
    def _read(self):
        ln = struct.unpack("<i", _rx(self.s, 4))[0]
        d = _rx(self.s, ln)
        return struct.unpack("<ii", d[:8])[0], d[8:-2].decode("utf-8", "replace")
    def cmd(self, c):
        self.s.sendall(_pack(2, 2, c))
        return self._read()[1]

if __name__ == "__main__":
    r = Rcon()
    print(r.cmd(" ".join(sys.argv[1:])))
