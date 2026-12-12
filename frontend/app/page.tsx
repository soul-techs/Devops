

export const dynamic = "force-dynamic";

type Message = {id: number, content: string} ;

export default async function Home() {
    const api = process.env.API_URL ?? "http://localhost:3000";
  const res = await fetch (`${api}/messages`,{cache: "no-store"});
  const messages: Message[] = await res.json();
  
  
  return (
    <main style = {{padding: 24}}>
      <h1>Messages v3</h1>

      <ul>
        {messages.map((m) => (
          <li key={m.id}>{m.content}</li>
        ))}
        </ul>
        </main>
  );
  
}