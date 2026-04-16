from fastapi import FastAPI, HTTPException
from pydantic import BaseModel
from typing import List, Dict

app = FastAPI()

# In-memory message store
messages_store: Dict[str, List[str]] = {"app_a": [], "app_b": []}

class Message(BaseModel):
    to_app: str
    message: str

@app.post("/send_message")
async def send_message(message: Message):
    if message.to_app not in messages_store:
        raise HTTPException(status_code=404, detail="Application not found")
    
    # Append the message to the respective application's message store
    messages_store[message.to_app].append(message.message)
    return {"status": "Message sent successfully"}

@app.get("/receive_message/{app_name}")
async def receive_message(app_name: str):
    if app_name not in messages_store:
        raise HTTPException(status_code=404, detail="Application not found")
    
    # Return all messages for the specified application
    return {"messages": messages_store[app_name]}

@app.post("/clear_messages/{app_name}")
async def clear_messages(app_name: str):
    if app_name in messages_store:
        messages_store[app_name] = []
        return {"status": "Messages cleared"}
    else:
        raise HTTPException(status_code=404, detail="Application not found")